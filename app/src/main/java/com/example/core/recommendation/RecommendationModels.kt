package com.example.core.recommendation

import com.example.core.model.Song

enum class RecommendationFilter(val displayName: String, val badge: String) {
    ALL("All", "✨"),
    FAMILIAR("Familiar", "❤️"),
    DISCOVER("Discover", "🚀"),
    SIMILAR_VIBE("Similar Vibe", "🎵")
}

enum class RadioMode {
    AUTOPLAY,
    SONG_RADIO,
    ARTIST_RADIO,
    GENRE_RADIO,
    MOOD_RADIO,
    PLAYLIST_RADIO
}

enum class InteractionEventType {
    PLAY,
    COMPLETE,
    SKIP,
    LIKE,
    DISLIKE,
    REPLAY,
    PLAYLIST_ADD,
    PLAYLIST_REMOVE,
    SEARCH_SONG,
    SEARCH_ARTIST,
    ALBUM_PLAY,
    SAVE,
    SHARE
}

enum class SwarixMood(val displayName: String, val aliases: Set<String>) {
    HAPPY("Happy", setOf("happy", "feel-good", "feel good", "cheerful", "upbeat", "joy")),
    SAD("Sad", setOf("sad", "heartbreak", "breakup", "melancholy", "lonely")),
    ROMANTIC("Romantic", setOf("romantic", "love", "romance", "duet", "ishq", "pyar")),
    EMOTIONAL("Emotional", setOf("emotional", "soulful", "touching", "deep", "sufi")),
    ENERGETIC("Energetic", setOf("energetic", "high energy", "energy", "hype", "pump")),
    RELAXING("Relaxing", setOf("relaxing", "relax", "soothing", "unwind")),
    CALM("Calm", setOf("calm", "peaceful", "meditation", "serene", "soft")),
    MOTIVATIONAL("Motivational", setOf("motivational", "inspirational", "motivate", "anthem")),
    PARTY("Party", setOf("party", "dance", "club", "celebration", "bhangra")),
    DEVOTIONAL("Devotional", setOf("devotional", "bhajan", "spiritual", "aarti", "mantra")),
    FOCUS("Focus", setOf("focus", "study", "concentration", "lo-fi", "lofi", "ambient")),
    WORKOUT("Workout", setOf("workout", "gym", "running", "cardio", "training")),
    CHILL("Chill", setOf("chill", "night drive", "vibe", "indie", "acoustic"));

    companion object {
        fun fromString(raw: String): SwarixMood? {
            val lower = raw.trim().lowercase()
            if (lower.isBlank()) return null
            return entries.firstOrNull { mood ->
                mood.displayName.equals(lower, ignoreCase = true) ||
                    mood.aliases.any { lower.contains(it) }
            }
        }
    }
}

enum class SupportedLanguage(val displayName: String) {
    HINDI("Hindi"),
    ENGLISH("English"),
    PUNJABI("Punjabi"),
    HARYANVI("Haryanvi"),
    BHOJPURI("Bhojpuri"),
    TAMIL("Tamil"),
    TELUGU("Telugu"),
    MALAYALAM("Malayalam"),
    KANNADA("Kannada"),
    MARATHI("Marathi"),
    BENGALI("Bengali"),
    GUJARATI("Gujarati"),
    INSTRUMENTAL("Instrumental"),
    UNKNOWN("Unknown")
}

/**
 * Configurable hybrid scoring weights.
 * Initial experimental weights summing to 1.0:
 * - 25% Audio and Content Similarity
 * - 20% User Music Taste
 * - 15% Language Preference
 * - 15% Mood Similarity
 * - 10% Genre Similarity
 * - 10% User Behaviour (Collaborative + Sequential transitions)
 * - 5% Music Discovery
 */
data class RecommendationWeights(
    val audioAndContentSimilarity: Double = 0.25,
    val userTasteProfile: Double = 0.20,
    val languageCompatibility: Double = 0.15,
    val moodCompatibility: Double = 0.15,
    val genreCompatibility: Double = 0.10,
    val userBehaviour: Double = 0.10,
    val musicDiscovery: Double = 0.05
) {
    // Legacy aliases preserved for backward compatibility
    val musicalSimilarity: Double get() = audioAndContentSimilarity
    val artistAlbumRelevance: Double get() = 0.05
    val sessionContext: Double get() = 0.05
}

data class FeedbackWeightsConfig(
    val playWeight: Double = 1.0,
    val completeWeight: Double = 2.5,
    val skipWeight: Double = -2.0,
    val likeWeight: Double = 4.0,
    val dislikeWeight: Double = -6.0,
    val replayWeight: Double = 3.5,
    val playlistAddWeight: Double = 3.0,
    val playlistRemoveWeight: Double = -2.0,
    val searchSongIntentWeight: Double = 0.4,
    val searchArtistIntentWeight: Double = 0.5,
    val albumPlayWeight: Double = 1.5,
    val saveWeight: Double = 3.0,
    val shareWeight: Double = 3.5
) {
    fun weightFor(event: InteractionEventType): Double = when (event) {
        InteractionEventType.PLAY -> playWeight
        InteractionEventType.COMPLETE -> completeWeight
        InteractionEventType.SKIP -> skipWeight
        InteractionEventType.LIKE -> likeWeight
        InteractionEventType.DISLIKE -> dislikeWeight
        InteractionEventType.REPLAY -> replayWeight
        InteractionEventType.PLAYLIST_ADD -> playlistAddWeight
        InteractionEventType.PLAYLIST_REMOVE -> playlistRemoveWeight
        InteractionEventType.SEARCH_SONG -> searchSongIntentWeight
        InteractionEventType.SEARCH_ARTIST -> searchArtistIntentWeight
        InteractionEventType.ALBUM_PLAY -> albumPlayWeight
        InteractionEventType.SAVE -> saveWeight
        InteractionEventType.SHARE -> shareWeight
    }
}

data class CooldownConfig(
    val strictHistoryWindow: Int = 50,
    val strongPenaltyWindow: Int = 20,
    val moderateHistoryWindow: Int = 10,
    val artistCooldownTracks: Int = 2,
    val albumCooldownTracks: Int = 3
)

data class ExplorationConfig(
    val highlyRelevantRatio: Double = 0.70,
    val relatedDiscoveryRatio: Double = 0.20,
    val newExplorationRatio: Double = 0.10,
    val samplingTemperature: Double = 0.35,
    val maxSameArtistPerBatch: Int = 2
)

data class SonicCluster(
    val name: String,
    val language: String,
    val artists: Set<String>,
    val genres: Set<String>,
    val moods: Set<String>,
    val clashClusterNames: Set<String> = emptySet()
)

data class UserTasteProfile(
    val topArtists: Set<String> = emptySet(),
    val topGenres: Set<String> = emptySet(),
    val preferredLanguages: Set<String> = emptySet(),
    val favoriteMoods: Set<String> = emptySet(),
    val likedSongIds: Set<String> = emptySet(),
    val skippedSongIds: Set<String> = emptySet(),
    val completedSongIds: Set<String> = emptySet(),
    // Extended continuous learning signals
    val dislikedSongIds: Set<String> = emptySet(),
    val replayedSongIds: Set<String> = emptySet(),
    val playlistSavedSongIds: Set<String> = emptySet(),
    val searchedSongIds: Set<String> = emptySet(),
    val searchedArtists: Set<String> = emptySet(),
    val favoriteAlbums: Set<String> = emptySet(),
    val recentlyDiscoveredArtists: Set<String> = emptySet(),
    val artistAffinities: Map<String, Double> = emptyMap(),
    val genreAffinities: Map<String, Double> = emptyMap(),
    val languageAffinities: Map<String, Double> = emptyMap(),
    val moodAffinities: Map<String, Double> = emptyMap(),
    val timeSlotMoodAffinities: Map<String, Map<String, Double>> = emptyMap(),
    val averageCompletionRate: Float = 0.5f,
    val averageSkipRate: Float = 0.1f,
    val totalPlaysCount: Int = 0
) {
    val isColdStart: Boolean
        get() = totalPlaysCount < 3 && likedSongIds.isEmpty() && artistAffinities.isEmpty()
}

data class RecommendationContext(
    val currentSong: Song? = null,
    val sessionHistory: List<Song> = emptyList(),
    val recentHistory50Ids: List<String> = emptyList(),
    val upcomingQueueIds: Set<String> = emptySet(),
    val recentArtistNames: List<String> = emptyList(),
    val recentAlbumNames: List<String> = emptyList(),
    val userProfile: UserTasteProfile? = null,
    val filter: RecommendationFilter = RecommendationFilter.ALL,
    val radioMode: RadioMode = RadioMode.AUTOPLAY,
    val explicitMood: String? = null,
    val explicitPreferredLanguages: Set<String> = emptySet(),
    val personalizationEnabled: Boolean = true,
    val timeSlot: String = "evening",
    val weights: RecommendationWeights = RecommendationWeights(),
    val explorationConfig: ExplorationConfig = ExplorationConfig(),
    val cooldownConfig: CooldownConfig = CooldownConfig(),
    val collaborativeScores: Map<String, Double> = emptyMap(),
    val sequentialScores: Map<String, Double> = emptyMap(),
    val playlistCoOccurrenceScores: Map<String, Double> = emptyMap(),
    val twoTowerScores: Map<String, Double> = emptyMap(),
    val bartBanditSnapshot: SpotifyBaRTBanditService.BaRTSnapshot? = null,
    val deterministic: Boolean = false
)

data class ScoreBreakdown(
    val audioAndContentScore: Double,
    val userTasteScore: Double,
    val languageScore: Double,
    val moodScore: Double,
    val genreScore: Double,
    val behaviourScore: Double,
    val discoveryScore: Double,
    val penaltiesApplied: Double,
    val boostsApplied: Double,
    val finalScore: Double,
    val reason: String,
    val twoTowerScore: Double = 0.0,
    val bartScore: Double = 0.0,
    val objectiveSat: Double = 0.0,
    val objectiveDiscovery: Double = 0.0
)

data class ScoredRecommendation(
    val song: Song,
    val score: Double,
    val breakdown: ScoreBreakdown
)

data class RecommendationQualityMetrics(
    val totalImpressions: Int = 0,
    val clickThroughRate: Double = 0.0,
    val completionRate: Double = 0.0,
    val skipRate: Double = 0.0,
    val repeatRate: Double = 0.0,
    val acceptanceRate: Double = 0.0,
    val artistDiversity: Double = 0.0,
    val genreDiversity: Double = 0.0,
    val languageAccuracy: Double = 0.0,
    val discoveryRate: Double = 0.0,
    val queueFailureRate: Double = 0.0
)
