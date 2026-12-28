package com.example.core.recommendation

import com.example.core.model.Song

/**
 * Intelligent Configurable Hybrid Ranking Service.
 *
 * Combines 7 normalized signals [0.0 .. 1.0]:
 * - 25% Audio and Content Similarity
 * - 20% User Music Taste Profile
 * - 15% Language Preference & Compatibility
 * - 15% Mood Similarity & Context
 * - 10% Genre & Subgenre Similarity
 * - 10% User Behaviour (Collaborative Matrix Factorization + Sequential Markov Transitions)
 * - 5% Music Discovery (Exploration novelty for under-played or fresh artists)
 *
 * Applies positive behavioral boosts (liked, completed, replayed, saved)
 * and negative penalties (disliked, repeatedly skipped, recent cooldowns, queue duplicates, clashes).
 */
object RecommendationRankingService {

    fun scoreCandidate(
        candidate: Song,
        baseSong: Song?,
        context: RecommendationContext
    ): ScoredRecommendation {
        val w = context.weights
        val profile = if (context.personalizationEnabled) context.userProfile else null

        if (baseSong != null && candidate.id == baseSong.id) {
            return ScoredRecommendation(
                song = candidate,
                score = -999.0,
                breakdown = ScoreBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 999.0, 0.0, -999.0, "Same as current song")
            )
        }

        if (!candidate.isAvailable || candidate.contentUri.isBlank()) {
            return ScoredRecommendation(
                song = candidate,
                score = -999.0,
                breakdown = ScoreBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 999.0, 0.0, -999.0, "Unavailable track")
            )
        }

        if (profile?.dislikedSongIds?.contains(candidate.id) == true) {
            return ScoredRecommendation(
                song = candidate,
                score = -800.0,
                breakdown = ScoreBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 800.0, 0.0, -800.0, "Explicitly disliked")
            )
        }

        val candLang = LanguageRecommendationService.inferLanguage(candidate)
        val baseLang = if (baseSong != null) LanguageRecommendationService.inferLanguage(baseSong) else {
            context.explicitPreferredLanguages.firstOrNull()
                ?: profile?.preferredLanguages?.firstOrNull()
                ?: candLang
        }

        val baseCluster = baseSong?.let { SmartRecommendationEngine.findMatchingCluster(it) }
        val candCluster = SmartRecommendationEngine.findMatchingCluster(candidate)

        // Strict cluster clash guard (only blocks strongly conflicting cultural/tempo clusters unless user explicitly listens to both)
        val isClusterClash = baseCluster != null && candCluster != null &&
            (baseCluster.clashClusterNames.contains(candCluster.name) || candCluster.clashClusterNames.contains(baseCluster.name))

        val (languageScore, isLanguageClash) = LanguageRecommendationService.computeLanguageCompatibility(
            candidateLang = candLang,
            baseLang = baseLang,
            userProfile = profile,
            explicitPreferredLanguages = context.explicitPreferredLanguages,
            personalizationEnabled = context.personalizationEnabled
        )

        if (isLanguageClash && context.radioMode != RadioMode.MOOD_RADIO && context.radioMode != RadioMode.GENRE_RADIO) {
            return ScoredRecommendation(
                song = candidate,
                score = -350.0,
                breakdown = ScoreBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 350.0, 0.0, -350.0, "Language mismatch ($candLang vs $baseLang)")
            )
        }

        // 1. Audio, Content & Spotify Two-Tower Latent Similarity (Weight: 25%)
        val twoTowerScore = context.twoTowerScores[candidate.id] ?: if (baseSong != null) {
            val seedVec = SpotifyTwoTowerModel.encodeItemEmbedding(baseSong)
            val candVec = SpotifyTwoTowerModel.encodeItemEmbedding(candidate)
            SpotifyTwoTowerModel.cosineDot(seedVec, candVec)
        } else 0.45

        val baseContentSim = if (baseSong != null) {
            AudioSimilarityService.computeSimilarity(candidate, baseSong).combinedSimilarity
        } else {
            twoTowerScore
        }
        val audioContentScore = (baseContentSim * 0.58 + twoTowerScore * 0.42).coerceIn(0.0, 1.0)

        // 2. User Music Taste Score (Weight: 20%) - 0 when personalization disabled
        val candArtists = AudioSimilarityService.tokenizeArtists(candidate.artist)
        val userTasteScore = if (context.personalizationEnabled && profile != null) {
            val artistAffinity = candArtists.maxOfOrNull { profile.artistAffinities[it] ?: 0.0 } ?: 0.0
            val genreAffinity = profile.genreAffinities[candidate.genre]
                ?: profile.genreAffinities.entries.firstOrNull { candidate.genre.contains(it.key, ignoreCase = true) }?.value
                ?: 0.0
            val candMood = MoodRecommendationService.resolveMood(candidate).displayName
            val moodAffinity = profile.moodAffinities[candMood] ?: 0.0
            val langAffinity = profile.languageAffinities[candLang] ?: 0.0
            val albumAffinity = if (profile.favoriteAlbums.contains(candidate.album)) 1.0 else 0.0
            (artistAffinity * 0.40 + genreAffinity * 0.20 + moodAffinity * 0.20 + langAffinity * 0.15 + albumAffinity * 0.05)
                .coerceIn(0.0, 1.0)
        } else {
            // Cold start / non-personalized neutral taste score
            if (candidate.isFavorite && context.personalizationEnabled) 0.6 else 0.35
        }

        // 3. Mood Compatibility & Time-of-Day Context (Weight: 15%)
        val (moodScoreBase, isMoodClash) = if (baseSong != null) {
            MoodRecommendationService.computeMoodCompatibility(candidate, baseSong, context.explicitMood)
        } else {
            val targetMood = context.explicitMood?.let { SwarixMood.fromString(it) }
            val candMood = MoodRecommendationService.resolveMood(candidate)
            if (targetMood != null) {
                if (targetMood == candMood) (1.0 to false)
                else if (MoodRecommendationService.isMoodClash(targetMood, candMood)) (0.0 to true)
                else if (MoodRecommendationService.isCompatibleMood(targetMood.displayName, candMood.displayName)) (0.7 to false)
                else (0.25 to false)
            } else {
                MoodRecommendationService.timeSlotAffinityBoost(candidate, context.timeSlot, profile) to false
            }
        }
        val timeAffinity = if (context.personalizationEnabled) {
            MoodRecommendationService.timeSlotAffinityBoost(candidate, context.timeSlot, profile)
        } else 0.5
        val moodScore = (moodScoreBase * 0.85 + timeAffinity * 0.15).coerceIn(0.0, 1.0)

        // 4. Genre & Subgenre Similarity (Weight: 10%)
        val genreScore = if (baseSong != null) {
            computeGenreScore(candidate, baseSong)
        } else {
            if (profile?.topGenres?.any { candidate.genre.contains(it, ignoreCase = true) } == true) 0.8 else 0.4
        }

        // 5. User Behaviour Score: Collaborative Filtering + Sequential Transitions (Weight: 10%)
        val collabScore = context.collaborativeScores[candidate.id] ?: 0.0
        val seqScore = context.sequentialScores[candidate.id] ?: 0.0
        val coOccurScore = context.playlistCoOccurrenceScores[candidate.id] ?: 0.0
        val behaviourScore = if (context.personalizationEnabled) {
            (collabScore * 0.45 + seqScore * 0.40 + coOccurScore * 0.15).coerceIn(0.0, 1.0)
        } else {
            (seqScore * 0.50 + coOccurScore * 0.50).coerceIn(0.0, 1.0)
        }

        // 6. Spotify BaRT Contextual Bandit Discovery & Exposure Score (Weight: 5%)
        val isNewArtist = candArtists.none { profile?.topArtists?.contains(it) == true } &&
            (baseSong == null || AudioSimilarityService.jaccardSimilarity(candArtists, AudioSimilarityService.tokenizeArtists(baseSong.artist)) == 0.0)
        val isUnderPlayed = candidate.playCount <= 2
        val baseNovelty = when {
            isNewArtist && isUnderPlayed -> 1.0
            isNewArtist -> 0.75
            isUnderPlayed -> 0.65
            else -> 0.15
        }
        val bartExplorationWeight = (context.explorationConfig.relatedDiscoveryRatio + context.explorationConfig.newExplorationRatio)
            .coerceIn(0.10, 0.70)
        val bartEval = SpotifyBaRTBanditService.scoreTrack(
            song = candidate,
            snapshot = context.bartBanditSnapshot,
            explorationWeight = bartExplorationWeight,
            deterministic = context.deterministic,
            rng = if (context.deterministic) null else kotlin.random.Random
        )
        val discoveryScore = (baseNovelty * 0.45 + bartEval.combinedBanditScore * 0.55).coerceIn(0.0, 1.0)

        // Spotify Multi-Objective P(SAT) & P(Discovery) telemetry signals
        val pSat = (audioContentScore * 0.35 + userTasteScore * 0.30 + moodScore * 0.20 + behaviourScore * 0.15)
            .coerceIn(0.0, 1.0)
        val pDiscovery = (discoveryScore * 0.60 + bartEval.exploreUcbBonus * 0.40).coerceIn(0.0, 1.0)

        // Combine weighted normalized components + Multi-Objective SAT synergy on a 0..100 scale
        var weightedSum = (
            (audioContentScore * w.audioAndContentSimilarity) +
                (userTasteScore * w.userTasteProfile) +
                (languageScore * w.languageCompatibility) +
                (moodScore * w.moodCompatibility) +
                (genreScore * w.genreCompatibility) +
                (behaviourScore * w.userBehaviour) +
                (discoveryScore * w.musicDiscovery)
            ) * 100.0 + (twoTowerScore * 6.0) + (bartEval.exploitExpectation * 4.0)

        // Negative & Positive behavioral signals
        var penalties = 0.0
        var boosts = 0.0

        if (isClusterClash) penalties += 45.0
        if (isMoodClash) penalties += 25.0

        val baseIsEdit = baseSong != null && AudioSimilarityService.isLowQualityRemixOrEdit(baseSong)
        if (!baseIsEdit && AudioSimilarityService.isLowQualityRemixOrEdit(candidate)) {
            penalties += 26.0
        }

        val repPenalty = AntiRepetitionService.computeRepetitionPenalty(candidate, context) * 80.0
        penalties += repPenalty

        if (context.personalizationEnabled && profile != null) {
            if (profile.skippedSongIds.contains(candidate.id)) penalties += 32.0
            if (profile.likedSongIds.contains(candidate.id) || candidate.isFavorite) boosts += 14.0
            if (profile.completedSongIds.contains(candidate.id)) boosts += 9.0
            if (profile.replayedSongIds.contains(candidate.id)) boosts += 11.0
            if (profile.playlistSavedSongIds.contains(candidate.id)) boosts += 8.0

            val matchesSearchedArtist = candArtists.any { profile.searchedArtists.contains(it) }
            val matchesSearchedSong = profile.searchedSongIds.contains(candidate.id)
            if (matchesSearchedArtist || matchesSearchedSong) {
                boosts += when (context.filter) {
                    RecommendationFilter.DISCOVER -> 7.5
                    RecommendationFilter.ALL -> 3.5
                    else -> 0.0
                }
            }
        } else if (context.personalizationEnabled && candidate.isFavorite) {
            boosts += 10.0
        }

        // Modulate according to explicit UI Quick Filter Pill (ALL / FAMILIAR / DISCOVER / SIMILAR_VIBE)
        val samePrimaryArtist = baseSong != null && AudioSimilarityService.jaccardSimilarity(
            candArtists,
            AudioSimilarityService.tokenizeArtists(baseSong.artist)
        ) > 0.0
        val isKnownArtist = samePrimaryArtist || candArtists.any { profile?.topArtists?.contains(it) == true }

        when (context.filter) {
            RecommendationFilter.ALL -> {}
            RecommendationFilter.FAMILIAR -> {
                if (samePrimaryArtist) boosts += 24.0
                if (isKnownArtist) boosts += 12.0
                if (candidate.isFavorite || profile?.completedSongIds?.contains(candidate.id) == true) boosts += 20.0
                if (candidate.playCount > 0) boosts += 10.0
                if (!isKnownArtist && candidate.playCount == 0 && !candidate.isFavorite) penalties += 12.0
            }
            RecommendationFilter.DISCOVER -> {
                if (!samePrimaryArtist) boosts += 28.0
                if (isUnderPlayed) boosts += 20.0
                if (isNewArtist) boosts += 15.0
            }
            RecommendationFilter.SIMILAR_VIBE -> {
                if (audioContentScore >= 0.45) boosts += 16.0
                if (moodScore >= 0.65) boosts += 24.0
                if (languageScore >= 0.9) boosts += 18.0
                if (moodScore < 0.45) penalties += 14.0
            }
        }

        // Radio Mode specific refinements
        when (context.radioMode) {
            RadioMode.ARTIST_RADIO -> if (samePrimaryArtist) boosts += 25.0
            RadioMode.GENRE_RADIO -> if (genreScore >= 0.7) boosts += 20.0
            RadioMode.MOOD_RADIO -> if (moodScore >= 0.85) boosts += 25.0
            else -> {}
        }

        val finalScore = (weightedSum + boosts - penalties)

        val reason = buildString {
            append("2T=${(twoTowerScore * 100).toInt()}%")
            append(" SAT=${(pSat * 100).toInt()}%")
            append(" BaRT=${(bartEval.combinedBanditScore * 100).toInt()}%")
            append(" lang=$candLang(${(languageScore * 100).toInt()}%)")
            append(" mood=${MoodRecommendationService.resolveMood(candidate).displayName}")
            if (seqScore > 0.2) append(" seq=${(seqScore * 100).toInt()}%")
            if (collabScore > 0.3) append(" cf=${(collabScore * 100).toInt()}%")
        }

        return ScoredRecommendation(
            song = candidate,
            score = finalScore,
            breakdown = ScoreBreakdown(
                audioAndContentScore = audioContentScore,
                userTasteScore = userTasteScore,
                languageScore = languageScore,
                moodScore = moodScore,
                genreScore = genreScore,
                behaviourScore = behaviourScore,
                discoveryScore = discoveryScore,
                penaltiesApplied = penalties,
                boostsApplied = boosts,
                finalScore = finalScore,
                reason = reason,
                twoTowerScore = twoTowerScore,
                bartScore = bartEval.combinedBanditScore,
                objectiveSat = pSat,
                objectiveDiscovery = pDiscovery
            )
        )
    }

    private fun computeGenreScore(candidate: Song, baseSong: Song): Double {
        if (baseSong.genre.isBlank() || candidate.genre.isBlank()) return 0.35
        if (baseSong.genre.equals(candidate.genre, ignoreCase = true)) return 1.0
        if (baseSong.genre.contains(candidate.genre, ignoreCase = true) ||
            candidate.genre.contains(baseSong.genre, ignoreCase = true)) {
            return 0.75
        }
        if (baseSong.subgenre.isNotBlank() && candidate.subgenre.equals(baseSong.subgenre, ignoreCase = true)) {
            return 0.80
        }
        val t1 = baseSong.genre.lowercase().split(Regex("[\\s/,&|-]+")).filter { it.length >= 3 }.toSet()
        val t2 = candidate.genre.lowercase().split(Regex("[\\s/,&|-]+")).filter { it.length >= 3 }.toSet()
        return (AudioSimilarityService.jaccardSimilarity(t1, t2) * 0.85).coerceIn(0.0, 1.0)
    }
}
