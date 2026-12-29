package com.example.core.smartplaylist

import androidx.compose.ui.graphics.Color
import com.example.core.model.ListeningStats
import com.example.core.model.Playlist
import com.example.core.model.Song
import com.example.core.recommendation.AudioSimilarityService
import com.example.core.recommendation.LanguageRecommendationService
import com.example.core.recommendation.UserTasteProfile

/**
 * Spotify Premium-style Daily Mix curated by the AI Smart Playlist Engine.
 */
data class DailyMix(
    val id: String,
    val mixNumber: Int,
    val title: String,
    val subtitle: String,
    val moodTag: String,
    val primaryGenre: String,
    val coverUri: String,
    val gradientStart: Color,
    val gradientEnd: Color,
    val songs: List<Song>,
    val reason: String
) {
    fun toPlaylist(): Playlist {
        return Playlist(
            id = mixNumber.toLong() + 1000L,
            name = title,
            description = "$reason • Featuring $subtitle",
            coverUri = coverUri,
            trackCount = songs.size,
            isSmart = true
        )
    }
}

/**
 * AI-driven smart playlist generator that uses the existing mood tagging system,
 * listening history, and genre affinity to curate personalized 'Daily Mix' style playlists.
 */
object SmartPlaylistGenerator {

    private val MIX_GRADIENTS = listOf(
        Pair(Color(0xFFE29578), Color(0xFF006D77)), // 1. Chill Sunset (Amber & Teal)
        Pair(Color(0xFFD7BC83), Color(0xFF590D22)), // 2. Romance (Gold & Velvet Red)
        Pair(Color(0xFF00B4D8), Color(0xFF03045E)), // 3. Workout (Electric Blue & Midnight)
        Pair(Color(0xFF52B788), Color(0xFF1B4332)), // 4. Focus (Emerald & Deep Pine)
        Pair(Color(0xFFFF007F), Color(0xFF3A0CA3)), // 5. Party (Neon Magenta & Indigo)
        Pair(Color(0xFFF4A261), Color(0xFF264653))  // 6. Nostalgia / Classics (Ochre & Slate)
    )

    private val MOOD_COVERS = mapOf(
        "Chill" to "https://images.unsplash.com/photo-1518495973542-4542c06a5843?w=600&auto=format&fit=crop&q=80",
        "Romance" to "https://images.unsplash.com/photo-1516589178581-6cd7833ae3b2?w=600&auto=format&fit=crop&q=80",
        "Workout" to "https://images.unsplash.com/photo-1517838277536-f5f99be501cd?w=600&auto=format&fit=crop&q=80",
        "Focus" to "https://images.unsplash.com/photo-1434030216411-0b793f4b4173?w=600&auto=format&fit=crop&q=80",
        "Party" to "https://images.unsplash.com/photo-1492684223066-81342ee5ff30?w=600&auto=format&fit=crop&q=80",
        "Devotional" to "https://images.unsplash.com/photo-1506744038136-46273834b3fb?w=600&auto=format&fit=crop&q=80",
        "Sad" to "https://images.unsplash.com/photo-1516589178581-6cd7833ae3b2?w=600&auto=format&fit=crop&q=80",
        "Indie" to "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=600&auto=format&fit=crop&q=80",
        "Old Hits" to "https://images.unsplash.com/photo-1539185441755-769473a23570?w=600&auto=format&fit=crop&q=80"
    )

    fun generateDailyMixes(
        allSongs: List<Song>,
        recentlyPlayed: List<Song>,
        favoriteSongs: List<Song>,
        preferredMoods: Set<String>,
        stats: ListeningStats? = null,
        userProfile: UserTasteProfile? = null
    ): List<DailyMix> {
        if (allSongs.isEmpty()) return emptyList()

        val dislikedIds = userProfile?.dislikedSongIds ?: emptySet()
        val skippedIds = userProfile?.skippedSongIds ?: emptySet()
        val eligiblePool = allSongs.filter {
            it.isAvailable && it.contentUri.isNotBlank() && !dislikedIds.contains(it.id)
        }.ifEmpty { allSongs }

        // 1. Calculate weights for artists, moods, and genres from listening history & profile
        val artistScores = mutableMapOf<String, Int>()
        val moodScores = mutableMapOf<String, Int>()
        val genreScores = mutableMapOf<String, Int>()

        userProfile?.artistAffinities?.forEach { (artist, aff) ->
            artistScores[artist] = (artistScores[artist] ?: 0) + (aff * 20).toInt()
        }
        userProfile?.moodAffinities?.forEach { (mood, aff) ->
            moodScores[mood] = (moodScores[mood] ?: 0) + (aff * 15).toInt()
        }

        // Weight by all-time plays
        eligiblePool.forEach { song ->
            val plays = song.playCount
            val primaryArtist = AudioSimilarityService.tokenizeArtists(song.artist).firstOrNull()
                ?: song.artist.lowercase().trim()
            artistScores[primaryArtist] = (artistScores[primaryArtist] ?: 0) + plays * 3
            moodScores[song.mood] = (moodScores[song.mood] ?: 0) + plays * 2
            genreScores[song.genre] = (genreScores[song.genre] ?: 0) + plays * 2
        }

        // Heavy boost for favorites
        favoriteSongs.forEach { fav ->
            val primaryArtist = AudioSimilarityService.tokenizeArtists(fav.artist).firstOrNull()
                ?: fav.artist.lowercase().trim()
            artistScores[primaryArtist] = (artistScores[primaryArtist] ?: 0) + 12
            moodScores[fav.mood] = (moodScores[fav.mood] ?: 0) + 10
            genreScores[fav.genre] = (genreScores[fav.genre] ?: 0) + 8
        }

        // Boost for recently played
        recentlyPlayed.forEachIndexed { index, recent ->
            val recencyWeight = (10 - index).coerceAtLeast(1)
            val primaryArtist = AudioSimilarityService.tokenizeArtists(recent.artist).firstOrNull()
                ?: recent.artist.lowercase().trim()
            artistScores[primaryArtist] = (artistScores[primaryArtist] ?: 0) + recencyWeight * 2
            moodScores[recent.mood] = (moodScores[recent.mood] ?: 0) + recencyWeight * 2
        }

        // Explicit user onboarding preferences
        preferredMoods.forEach { mood ->
            moodScores[mood] = (moodScores[mood] ?: 0) + 15
        }

        // 2. Determine targeted mix moods (sorted by computed affinity)
        val allMoods = listOf("Chill", "Romance", "Workout", "Focus", "Party", "Old Hits", "Indie", "Devotional")
        val sortedMoods = allMoods.sortedByDescending { moodScores[it] ?: 0 }

        val mixes = mutableListOf<DailyMix>()
        val usedAcrossMixes = mutableSetOf<String>()

        sortedMoods.take(5).forEachIndexed { index, targetMood ->
            val mixNumber = index + 1
            val (gradStart, gradEnd) = MIX_GRADIENTS[index % MIX_GRADIENTS.size]

            // Find matching songs: prioritize non-skipped, primary mood, then compatible genre/language affinity
            val baseCandidates = eligiblePool.filter { !skippedIds.contains(it.id) }.ifEmpty { eligiblePool }
            val matchingSongs = baseCandidates.filter { it.mood.equals(targetMood, ignoreCase = true) }
            val fallbackGenreSongs = baseCandidates.filter {
                !it.mood.equals(targetMood, ignoreCase = true) &&
                (genreScores[it.genre] ?: 0) > 0
            }

            val scoredSongs = (matchingSongs + fallbackGenreSongs).distinctBy { it.id }.sortedWith(
                compareByDescending<Song> { it.mood.equals(targetMood, ignoreCase = true) }
                    .thenByDescending { !usedAcrossMixes.contains(it.id) }
                    .thenByDescending { !AudioSimilarityService.isLowQualityRemixOrEdit(it) }
                    .thenByDescending {
                        val lang = LanguageRecommendationService.inferLanguage(it)
                        ((userProfile?.languageAffinities?.get(lang) ?: 0.0) * 10.0).toInt()
                    }
                    .thenByDescending { it.isFavorite }
                    .thenByDescending {
                        val primaryArtist = AudioSimilarityService.tokenizeArtists(it.artist).firstOrNull()
                            ?: it.artist.lowercase().trim()
                        (artistScores[primaryArtist] ?: 0) + it.playCount * 2
                    }
            )

            // Enforce per-artist cap (<= 2 per mix) + normalized title uniqueness + 1-2 fresh discovery picks
            val selected = mutableListOf<Song>()
            val artistMixCount = mutableMapOf<String, Int>()
            val seenMixBaseTitles = mutableSetOf<String>()

            // Reserve up to 2 fresh under-played discoveries matching mood/language if available
            val freshGems = scoredSongs.filter { it.playCount <= 1 && !usedAcrossMixes.contains(it.id) }.take(2)
            val orderedPool = (scoredSongs.filterNot { it in freshGems }.take(6) + freshGems + scoredSongs).distinctBy { it.id }

            for (cand in orderedPool) {
                if (selected.size >= 8) break
                val baseTitle = AudioSimilarityService.normalizeBaseTitle(cand.title)
                if (baseTitle.length >= 3 && !seenMixBaseTitles.add(baseTitle) && orderedPool.size > 10) continue
                val primaryArtist = AudioSimilarityService.tokenizeArtists(cand.artist).firstOrNull()
                    ?: cand.artist.lowercase().trim()
                val count = artistMixCount[primaryArtist] ?: 0
                if (count >= 2 && orderedPool.any { alt ->
                        alt !in selected &&
                            (artistMixCount[AudioSimilarityService.tokenizeArtists(alt.artist).firstOrNull() ?: alt.artist.lowercase().trim()] ?: 0) < 2
                    }) {
                    continue
                }
                selected.add(cand)
                artistMixCount[primaryArtist] = count + 1
            }

            val curatedTracks = selected.ifEmpty { eligiblePool.take(5) }
            curatedTracks.forEach { usedAcrossMixes.add(it.id) }

            // Extract top featured artists for subtitle
            val topArtists = curatedTracks.map { it.artist }.distinct().take(3).joinToString(", ")

            val topGenre = curatedTracks.groupingBy { it.genre }.eachCount().maxByOrNull { it.value }?.key ?: "Acoustic"
            val cover = curatedTracks.firstOrNull { it.artworkUri.isNotBlank() }?.artworkUri
                ?: MOOD_COVERS[targetMood]
                ?: ""

            val reason = when (index) {
                0 -> "Curated from your top $targetMood favorites & signature artists"
                1 -> "High-affinity $topGenre tracks aligned with your $targetMood vibe"
                2 -> "Balanced $topGenre mix with fresh discoveries for you"
                3 -> "Heartfelt $topGenre acoustic melodies tailored for you"
                4 -> "Upbeat energy anthems inspired by your listening history"
                else -> "Fresh $targetMood discoveries matching your personal taste"
            }

            mixes.add(
                DailyMix(
                    id = "daily_mix_$mixNumber",
                    mixNumber = mixNumber,
                    title = "Daily Mix $mixNumber",
                    subtitle = topArtists.ifEmpty { "Various Artists" },
                    moodTag = targetMood,
                    primaryGenre = topGenre,
                    coverUri = cover,
                    gradientStart = gradStart,
                    gradientEnd = gradEnd,
                    songs = curatedTracks,
                    reason = reason
                )
            )
        }

        // Mix 6: Spotify Discover Weekly • Two-Tower Fresh Sonic Gems
        val discoveryCandidates = eligiblePool
            .filter { !skippedIds.contains(it.id) && !usedAcrossMixes.contains(it.id) }
            .ifEmpty { eligiblePool.filter { !skippedIds.contains(it.id) } }
        val discoveryPool = discoveryCandidates
            .sortedWith(
                compareBy<Song> { it.playCount }
                    .thenByDescending { cand ->
                        val anchor = recentlyPlayed.firstOrNull() ?: favoriteSongs.firstOrNull()
                        if (anchor != null) {
                            val aVec = com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(anchor)
                            val cVec = com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(cand)
                            com.example.core.recommendation.SpotifyTwoTowerModel.cosineDot(aVec, cVec)
                        } else {
                            0.5
                        }
                    }
            )
            .take(8)
        if (discoveryPool.isNotEmpty()) {
            val (gradStart, gradEnd) = MIX_GRADIENTS[5 % MIX_GRADIENTS.size]
            val discoverArtists = discoveryPool.map { it.artist }.distinct().take(3).joinToString(", ")
            mixes.add(
                DailyMix(
                    id = "daily_mix_discover_weekly",
                    mixNumber = 6,
                    title = "Discover Weekly",
                    subtitle = discoverArtists.ifEmpty { "Fresh Picks" },
                    moodTag = "Discovery",
                    primaryGenre = discoveryPool.firstOrNull()?.genre ?: "Bollywood",
                    coverUri = discoveryPool.firstOrNull { it.artworkUri.isNotBlank() }?.artworkUri ?: MOOD_COVERS["Indie"] ?: "",
                    gradientStart = gradStart,
                    gradientEnd = gradEnd,
                    songs = discoveryPool,
                    reason = "Two-Tower sonic gems & new releases tailored to your taste"
                )
            )
        }

        return mixes
    }

    /**
     * Curates an instant custom smart playlist based on prompt or mood input.
     */
    fun generateCustomSmartPlaylist(
        prompt: String,
        allSongs: List<Song>,
        favoriteSongs: List<Song> = emptyList()
    ): DailyMix {
        val cleanPrompt = prompt.lowercase().trim()

        // Match against mood tags and genres
        val matchingMood = listOf("chill", "romance", "workout", "focus", "party", "devotional", "sad", "indie", "old hits")
            .firstOrNull { cleanPrompt.contains(it) } ?: "Chill"

        val matchingSongs = allSongs.filter { song ->
            cleanPrompt.contains(song.mood.lowercase()) ||
            cleanPrompt.contains(song.genre.lowercase()) ||
            cleanPrompt.contains(song.artist.lowercase()) ||
            cleanPrompt.contains(song.title.lowercase()) ||
            song.mood.equals(matchingMood, ignoreCase = true)
        }.ifEmpty {
            allSongs.filter { it.mood.equals(matchingMood, ignoreCase = true) }.ifEmpty { allSongs.take(6) }
        }

        val sorted = matchingSongs.sortedWith(
            compareByDescending<Song> { it.isFavorite }
                .thenByDescending { it.playCount }
        )

        val topArtists = sorted.map { it.artist }.distinct().take(3).joinToString(", ")
        val moodCap = matchingMood.replaceFirstChar { it.uppercase() }

        return DailyMix(
            id = "custom_smart_mix_${System.currentTimeMillis()}",
            mixNumber = 0,
            title = if (cleanPrompt.length in 3..25) cleanPrompt.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } } else "$moodCap Flow",
            subtitle = topArtists.ifEmpty { "Curated by Swarix AI" },
            moodTag = moodCap,
            primaryGenre = sorted.firstOrNull()?.genre ?: "Pop",
            coverUri = MOOD_COVERS[moodCap] ?: sorted.firstOrNull()?.artworkUri.orEmpty(),
            gradientStart = Color(0xFFD7BC83),
            gradientEnd = Color(0xFF1B231D),
            songs = sorted.take(12),
            reason = "AI Smart Curated based on \"$prompt\" & your audio listening history"
        )
    }

    /**
     * Generates a Spotify Daylist-style mix tailored to the current hour of the day
     * (Morning Focus, Afternoon Groove, Evening Drive, Late Night Chill).
     */
    fun generateTimeAwareDaylist(
        hour: Int,
        allSongs: List<Song>,
        recentlyPlayed: List<Song>,
        favoriteSongs: List<Song>,
        userProfile: UserTasteProfile? = null
    ): DailyMix {
        val (title, targetMood, fallbackReason) = when (hour) {
            in 5..11 -> Triple("Morning Focus & Acoustic", "Focus", "Gentle morning focus & uplifting vocals for your start")
            in 12..16 -> Triple("Afternoon Groove Mix", "Happy", "Balanced daytime Bollywood, Pop & Desi rhythms")
            in 17..21 -> Triple("Evening Drive & Desi Flow", "Party", "Golden-hour drive & energetic hits for your evening")
            else -> Triple("Late Night Chill & Soul", "Chill", "Deep night-time melodies & emotional favorites")
        }
        val disliked = userProfile?.dislikedSongIds ?: emptySet()
        val favIds = (favoriteSongs.map { it.id } + (userProfile?.likedSongIds ?: emptySet())).toSet()
        val recentIds = recentlyPlayed.map { it.id }.toSet()
        val eligible = allSongs.filter { !disliked.contains(it.id) }.ifEmpty { allSongs }
        val ranked = eligible.sortedWith(
            compareByDescending<Song> { it.mood.equals(targetMood, ignoreCase = true) || it.mood.contains(targetMood, ignoreCase = true) }
                .thenByDescending { it.isFavorite || favIds.contains(it.id) }
                .thenByDescending { recentIds.contains(it.id) }
                .thenByDescending { it.playCount }
        ).take(10)
        val topArtists = ranked.map { it.artist }.distinct().take(3).joinToString(", ")
        return DailyMix(
            id = "daylist_${targetMood.lowercase()}",
            mixNumber = 0,
            title = title,
            subtitle = topArtists.ifEmpty { "Personalized Daylist" },
            moodTag = targetMood,
            primaryGenre = ranked.firstOrNull()?.genre ?: "Mix",
            coverUri = ranked.firstOrNull { it.artworkUri.isNotBlank() }?.artworkUri ?: MOOD_COVERS[targetMood] ?: "",
            gradientStart = Color(0xFF1ED760),
            gradientEnd = Color(0xFF121820),
            songs = ranked,
            reason = fallbackReason
        )
    }

    data class AiQuickActivityPrompt(
        val id: String,
        val emoji: String,
        val title: String,
        val subtitle: String,
        val prompt: String
    )

    fun getOneTapActivityPrompts(hour: Int): List<AiQuickActivityPrompt> {
        val daylistCard = when (hour) {
            in 5..11 -> AiQuickActivityPrompt("day_now", "☀️", "Morning Flow", "Focus & light hits", "Make a morning acoustic and focus playlist")
            in 12..16 -> AiQuickActivityPrompt("day_now", "⚡", "Afternoon Boost", "Upbeat mix", "Create a fresh Bollywood and Pop mix for afternoon")
            in 17..21 -> AiQuickActivityPrompt("day_now", "🌆", "Evening Drive", "Sunset & Desi vibe", "Make an evening drive playlist with familiar and similar songs")
            else -> AiQuickActivityPrompt("day_now", "🌙", "Late Night Chill", "Soft & soulful", "Make a late night chill and romantic playlist")
        }
        return listOf(
            daylistCard,
            AiQuickActivityPrompt("blend_mix", "🔀", "50/50 Blend", "Familiar + Similar", "Mix 50% my familiar favorite songs and 50% similar new songs"),
            AiQuickActivityPrompt("similar_now", "🎵", "Similar To Playing", "Matched audio vibe", "Create a playlist of songs similar to what I am listening to now"),
            AiQuickActivityPrompt("haryanvi_power", "🔥", "Haryanvi & Desi", "Workout & Swag", "Make a high energy Haryanvi workout playlist with Masoom Sharma vibe")
        )
    }
}
