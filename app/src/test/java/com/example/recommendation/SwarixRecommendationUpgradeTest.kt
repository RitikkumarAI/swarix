package com.example.recommendation

import com.example.core.model.Song
import com.example.core.recommendation.AudioSimilarityService
import com.example.core.recommendation.LanguageRecommendationService
import com.example.core.recommendation.RecommendationFilter
import com.example.core.recommendation.SmartRecommendationEngine
import com.example.core.recommendation.UserTasteProfile
import com.example.core.smartplaylist.SmartPlaylistGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwarixRecommendationUpgradeTest {

    private fun song(
        id: String,
        title: String,
        artist: String,
        album: String = "Test Album",
        genre: String = "Bollywood",
        mood: String = "Romantic",
        language: String = "",
        subgenre: String = "",
        playCount: Int = 5,
        isFavorite: Boolean = false
    ): Song = Song(
        id = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = 220_000L,
        contentUri = "https://example.com/$id.mp3",
        genre = genre,
        mood = mood,
        isFavorite = isFavorite,
        playCount = playCount,
        language = language,
        subgenre = subgenre,
        isAvailable = true
    )

    @Test
    fun `base title normalization and low quality remix filter reject duplicate slowed and lofi floods`() {
        assertEquals(
            "kesariya",
            AudioSimilarityService.normalizeBaseTitle("Kesariya (From \"Brahmastra\")")
        )
        assertEquals(
            "kesariya",
            AudioSimilarityService.normalizeBaseTitle("Kesariya (Slowed & Reverb)")
        )
        assertEquals(
            "apnabanale",
            AudioSimilarityService.normalizeBaseTitle("Apna Bana Le (Lofi Flip)")
        )

        val cleanSong = song("c1", "Apna Bana Le", "Arijit Singh")
        val slowedSong = song("s1", "Apna Bana Le (Slowed & Reverb)", "Arijit Singh")
        val eightDSong = song("r1", "Tum Hi Ho (8D Audio)", "Arijit Singh")

        assertFalse(AudioSimilarityService.isLowQualityRemixOrEdit(cleanSong))
        assertTrue(AudioSimilarityService.isLowQualityRemixOrEdit(slowedSong))
        assertTrue(AudioSimilarityService.isLowQualityRemixOrEdit(eightDSong))

        val seed = song("seed", "Kesariya", "Arijit Singh", language = "Hindi")
        val pool = listOf(
            seed,
            song("dup_slowed", "Kesariya (Slowed & Reverb)", "Arijit Singh", language = "Hindi", playCount = 50),
            song("dup_movie", "Kesariya (From Brahmastra)", "Arijit Singh", language = "Hindi", playCount = 40),
            song("clean_1", "Shayad", "Arijit Singh", language = "Hindi"),
            song("clean_2", "Tera Yaar Hoon Main", "Arijit Singh", language = "Hindi"),
            song("clean_3", "Pehli Dafa", "Atif Aslam", language = "Hindi"),
            song("clean_4", "Raataan Lambiyan", "Jubin Nautiyal", language = "Hindi"),
            song("clean_4_edit", "Raataan Lambiyan (Slowed & Reverb)", "Jubin Nautiyal", language = "Hindi", playCount = 60),
            song("clean_5", "Pehle Bhi Main", "Vishal Mishra", language = "Hindi"),
            song("clean_6", "Bekhayali", "Sachet Tandon", language = "Hindi"),
            song("clean_7", "Hawayein", "Arijit Singh", language = "Hindi"),
            song("clean_8", "Ghungroo", "Vishal Dadlani", language = "Hindi")
        )

        val recs = SmartRecommendationEngine.getRankedRecommendations(
            baseSong = seed,
            pool = pool,
            filter = RecommendationFilter.ALL,
            limit = 6,
            deterministic = true
        )

        val ids = recs.map { it.id }.toSet()
        assertFalse("Should not repeat current song's slowed edit", "dup_slowed" in ids)
        assertFalse("Should not repeat current song's soundtrack variant", "dup_movie" in ids)
        assertFalse(
            "Low quality edit should not beat or duplicate clean original",
            "clean_4_edit" in ids
        )

        val cleanScore = SmartRecommendationEngine.scoreSongMatch(
            song("clean_x", "Agar Tum Saath Ho", "Arijit Singh", language = "Hindi"),
            seed
        )
        val editScore = SmartRecommendationEngine.scoreSongMatch(
            song("edit_x", "Agar Tum Saath Ho (Slowed & Reverb)", "Arijit Singh", language = "Hindi"),
            seed
        )
        assertTrue(
            "Clean song score ($cleanScore) should beat slowed/reverb edit ($editScore)",
            cleanScore > editScore
        )
    }

    @Test
    fun `language inference and sonic clusters resolve indie south indian and desi hip hop`() {
        val indieSong = song(
            id = "ind_1",
            title = "Husn",
            artist = "Anuv Jain",
            genre = "Indie Pop",
            mood = "Chill",
            subgenre = "Indian Indie"
        )
        val tamilSong = song(
            id = "tam_1",
            title = "Why This Kolaveri Di",
            artist = "Anirudh Ravichander",
            genre = "Film",
            mood = "Energetic"
        )
        val sidSriramSong = song(
            id = "tam_2",
            title = "Srivalli",
            artist = "Sid Sriram",
            genre = "Melody",
            mood = "Romantic"
        )
        val rapSong = song(
            id = "rap_1",
            title = "Mirchi",
            artist = "Divine",
            genre = "Hip-Hop",
            mood = "Gym"
        )

        assertEquals("Hindi", LanguageRecommendationService.inferLanguage(indieSong))
        assertEquals("Tamil", LanguageRecommendationService.inferLanguage(tamilSong))
        assertEquals("Tamil", LanguageRecommendationService.inferLanguage(sidSriramSong))
        assertEquals("Hindi", LanguageRecommendationService.inferLanguage(rapSong))

        val indieCluster = SmartRecommendationEngine.findMatchingCluster(indieSong)
        val southCluster = SmartRecommendationEngine.findMatchingCluster(tamilSong)
        val rapCluster = SmartRecommendationEngine.findMatchingCluster(rapSong)

        assertNotNull(indieCluster)
        assertTrue("Expected INDIAN_INDIE_POP, got $indieCluster", indieCluster.toString().contains("INDIAN_INDIE_POP"))
        assertNotNull(southCluster)
        assertTrue("Expected SOUTH_INDIAN_FILMI, got $southCluster", southCluster.toString().contains("SOUTH_INDIAN_FILMI"))
        assertNotNull(rapCluster)
        assertTrue("Expected DESI_RAP_HIPHOP, got $rapCluster", rapCluster.toString().contains("DESI_RAP_HIPHOP"))
    }

    @Test
    fun `quick filters and searched artist signals differentiate ranking and selection`() {
        val seed = song("seed", "Channa Mereya", "Arijit Singh", genre = "Bollywood", mood = "Sad", language = "Hindi")

        val familiarFav = song(
            "fam_1",
            "Phir Bhi Tumko Chaahunga",
            "Arijit Singh",
            mood = "Sad",
            language = "Hindi",
            playCount = 45,
            isFavorite = true
        )
        val freshSearchedArtist = song(
            "disc_1",
            "Khaab",
            "Akhil",
            genre = "Indie Pop",
            mood = "Sad",
            language = "Hindi",
            playCount = 0,
            isFavorite = false
        )
        val unplayedMatchingVibe = song(
            "vibe_1",
            "Humsafar",
            "Akhil Sachdeva",
            genre = "Bollywood",
            mood = "Sad",
            language = "Hindi",
            playCount = 0
        )
        val unplayedMismatchVibe = song(
            "vibe_mismatch",
            "Kala Chashma",
            "Badshah",
            genre = "Bollywood",
            mood = "Party",
            language = "Hindi",
            playCount = 10
        )

        val profile = UserTasteProfile(
            topArtists = setOf("arijit singh"),
            likedSongIds = setOf("fam_1"),
            searchedArtists = setOf("akhil"),
            artistAffinities = mapOf("arijit singh" to 0.95)
        )

        val familiarPool = listOf(familiarFav, freshSearchedArtist, unplayedMatchingVibe)
        val familiarRecs = SmartRecommendationEngine.getRankedRecommendations(
            baseSong = seed,
            pool = familiarPool,
            filter = RecommendationFilter.FAMILIAR,
            limit = 3,
            userProfile = profile,
            deterministic = true
        )
        assertEquals("FAMILIAR mode should rank high-play favorite first", "fam_1", familiarRecs.first().id)

        val discoverRecs = SmartRecommendationEngine.getRankedRecommendations(
            baseSong = seed,
            pool = familiarPool,
            filter = RecommendationFilter.DISCOVER,
            limit = 3,
            userProfile = profile,
            deterministic = true
        )
        assertFalse(
            "DISCOVER mode should not return already-favorite high-play track first",
            discoverRecs.first().id == "fam_1"
        )

        val searchedDiscoverScore = SmartRecommendationEngine.scoreSongMatch(
            freshSearchedArtist,
            seed,
            filter = RecommendationFilter.DISCOVER,
            userProfile = profile
        )
        val plainDiscoverScore = SmartRecommendationEngine.scoreSongMatch(
            freshSearchedArtist.copy(id = "plain_1", artist = "Unknown Singer"),
            seed,
            filter = RecommendationFilter.DISCOVER,
            userProfile = profile
        )
        assertTrue(
            "Searched artist ($searchedDiscoverScore) should outrank plain unknown ($plainDiscoverScore) in DISCOVER",
            searchedDiscoverScore > plainDiscoverScore
        )

        val vibePool = listOf(unplayedMatchingVibe, unplayedMismatchVibe, familiarFav)
        val vibeRecs = SmartRecommendationEngine.getRankedRecommendations(
            baseSong = seed,
            pool = vibePool,
            filter = RecommendationFilter.SIMILAR_VIBE,
            limit = 3,
            userProfile = profile,
            deterministic = true
        )
        assertTrue(
            "SIMILAR_VIBE should rank matching Sad vibe above Party mismatch",
            vibeRecs.indexOfFirst { it.id == "vibe_1" } < vibeRecs.indexOfFirst { it.id == "vibe_mismatch" }
                .let { if (it == -1) Int.MAX_VALUE else it }
        )
    }

    @Test
    fun `diversity optimization avoids consecutive same artist tracks when multiple artists exist`() {
        val seed = song("seed", "Tum Se Hi", "Mohit Chauhan", language = "Hindi", mood = "Romantic")
        val pool = listOf(
            song("a1", "Kesariya", "Arijit Singh", language = "Hindi", playCount = 50, isFavorite = true),
            song("a2", "Shayad", "Arijit Singh", language = "Hindi", playCount = 48, isFavorite = true),
            song("a3", "Hawayein", "Arijit Singh", language = "Hindi", playCount = 46, isFavorite = true),
            song("a4", "Ve Maahi", "Arijit Singh", language = "Hindi", playCount = 44, isFavorite = true),
            song("b1", "Tere Sang Yaara", "Atif Aslam", language = "Hindi", playCount = 20),
            song("c1", "Raataan Lambiyan", "Jubin Nautiyal", language = "Hindi", playCount = 18),
            song("d1", "Pehle Bhi Main", "Vishal Mishra", language = "Hindi", playCount = 16),
            song("e1", "Bol Do Na Zara", "Armaan Malik", language = "Hindi", playCount = 14)
        )

        val recs = SmartRecommendationEngine.getRankedRecommendations(
            baseSong = seed,
            pool = pool,
            filter = RecommendationFilter.ALL,
            limit = 6,
            deterministic = true
        )

        assertTrue("Expected at least 5 diverse recommendations", recs.size >= 5)
        val adjacentPairs = recs.zipWithNext()
        assertTrue(
            "No two consecutive tracks should share exact same artist: ${recs.map { it.artist }}",
            adjacentPairs.none { (first, second) ->
                first.artist.equals(second.artist, ignoreCase = true)
            }
        )
    }

    @Test
    fun `daily mixes exclude disliked and skipped songs cap artist repetition and avoid cross mix duplicates`() {
        val dislikedId = "disliked_hit"
        val skippedId = "skipped_hit"

        val songs = buildList {
            // 5 favorite tracks by Arijit Singh + 1 disliked & 1 skipped to test filtering + <=2 artist cap
            for (i in 1..5) {
                add(
                    song(
                        "arijit_$i",
                        "Arijit Hit $i",
                        "Arijit Singh",
                        genre = "Bollywood",
                        mood = "Romantic",
                        language = "Hindi",
                        playCount = 30 - i,
                        isFavorite = true
                    )
                )
            }
            add(song(dislikedId, "Disliked Superhit", "Shreya Ghoshal", mood = "Romantic", language = "Hindi", playCount = 99, isFavorite = true))
            add(song(skippedId, "Skipped Track", "Atif Aslam", mood = "Romantic", language = "Hindi", playCount = 80, isFavorite = true))

            val artists = listOf(
                "Shreya Ghoshal", "Atif Aslam", "Jubin Nautiyal", "Vishal Mishra",
                "Armaan Malik", "Darshan Raval", "Pritam", "KK",
                "Sonu Nigam", "Mohit Chauhan", "Shilpa Rao", "Tulsi Kumar",
                "Diljit Dosanjh", "Karan Aujla", "AP Dhillon", "Sidhu Moose Wala",
                "Gurdas Maan", "Harrdy Sandhu", "B Praak", "Jaani",
                "Prateek Kuhad", "Anuv Jain", "Ritviz", "The Local Train",
                "Zaeden", "King", "Aditya Rikhari", "Jasleen Royal",
                "Anirudh Ravichander", "Sid Sriram", "Divine", "Seedhe Maut"
            )
            val moods = listOf("Romantic", "Chill", "Energetic", "Focus")
            artists.forEachIndexed { idx, artistName ->
                repeat(2) { copyIdx ->
                    val m = moods[(idx + copyIdx) % moods.size]
                    val g = when {
                        idx in 20..27 -> "Indie Pop"
                        idx in 12..19 -> "Punjabi"
                        idx >= 28 -> "Hip-Hop"
                        else -> "Bollywood"
                    }
                    val l = if (idx in 12..19) "Punjabi" else "Hindi"
                    add(
                        song(
                            id = "lib_${idx}_$copyIdx",
                            title = "Track ${idx}_$copyIdx",
                            artist = artistName,
                            genre = g,
                            mood = m,
                            language = l,
                            playCount = if (copyIdx == 0) 10 else 0,
                            isFavorite = idx % 3 == 0 && copyIdx == 0
                        )
                    )
                }
            }
        }

        val profile = UserTasteProfile(
            topArtists = setOf("arijit singh", "shreya ghoshal"),
            likedSongIds = setOf("arijit_1", "arijit_2"),
            dislikedSongIds = setOf(dislikedId),
            skippedSongIds = setOf(skippedId),
            artistAffinities = mapOf("arijit singh" to 0.9, "prateek kuhad" to 0.6),
            languageAffinities = mapOf("hindi" to 0.85, "punjabi" to 0.5)
        )

        val mixes = SmartPlaylistGenerator.generateDailyMixes(
            allSongs = songs,
            recentlyPlayed = songs.filter { it.id.startsWith("arijit_") }.take(3),
            favoriteSongs = songs.filter { it.isFavorite },
            preferredMoods = setOf("Romantic", "Chill"),
            stats = null,
            userProfile = profile
        )

        assertTrue("Expected at least 2 Daily Mixes from rich catalog", mixes.size >= 2)

        val allIds = mixes.flatMap { mix -> mix.songs.map { it.id } }
        assertFalse("Disliked song must be excluded from Daily Mixes", dislikedId in allIds)
        assertFalse("Skipped song must be excluded from Daily Mixes", skippedId in allIds)
        assertEquals(
            "Daily Mixes should avoid repeating identical song IDs across mixes",
            allIds.size,
            allIds.toSet().size
        )

        mixes.forEach { mix ->
            val maxPerArtist = mix.songs
                .groupBy { it.artist.trim().lowercase() }
                .values
                .maxOfOrNull { it.size } ?: 0
            assertTrue(
                "Mix '${mix.title}' has $maxPerArtist tracks by one artist (cap is 2)",
                maxPerArtist <= 2
            )
        }
    }
}
