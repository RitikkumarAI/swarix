package com.example.ai

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.AiBlendMode
import com.example.core.ai.AiCopilotAction
import com.example.core.ai.AiDjMode
import com.example.core.ai.SwarixAiDjManager
import com.example.core.ai.SwarixAiOrchestrator
import com.example.core.model.EqualizerState
import com.example.core.model.Song
import com.example.core.recommendation.UserTasteProfile
import com.example.core.smartplaylist.SmartPlaylistGenerator
import com.example.core.voice.VoiceSearchEngine
import com.example.data.local.SwarixDatabase
import com.example.data.repository.MusicRepository
import com.example.speech.VoiceCommandManager
import com.example.speech.VoiceCommandResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SwarixAiCopilotVerificationTest {

    private lateinit var db: SwarixDatabase
    private lateinit var repository: MusicRepository

    private val localCatalog = listOf(
        Song(
            id = "loc_kesariya",
            title = "Kesariya",
            artist = "Arijit Singh, Pritam",
            album = "Brahmastra",
            durationMs = 268_000L,
            contentUri = "https://cdn.example/kesariya_320.mp4",
            artworkUri = "https://img.example/kesariya.jpg",
            genre = "Bollywood Romance",
            mood = "Romance",
            lyrics = "Kesariya tera ishq hai piya",
            language = "Hindi",
            releaseYear = 2022,
            playCount = 15,
            isFavorite = true
        ),
        Song(
            id = "loc_apna",
            title = "Apna Bana Le",
            artist = "Arijit Singh, Sachin-Jigar",
            album = "Bhediya",
            durationMs = 261_000L,
            contentUri = "https://cdn.example/apna_320.mp4",
            artworkUri = "https://img.example/apna.jpg",
            genre = "Bollywood Romance",
            mood = "Chill",
            lyrics = "Tu mera koi na hoke bhi kuch laage",
            language = "Hindi",
            releaseYear = 2022,
            playCount = 0
        ),
        Song(
            id = "loc_shayad",
            title = "Shayad",
            artist = "Pritam, Arijit Singh",
            album = "Love Aaj Kal",
            durationMs = 247_000L,
            contentUri = "https://cdn.example/shayad_320.mp4",
            artworkUri = "https://img.example/shayad.jpg",
            genre = "Bollywood Acoustic",
            mood = "Chill",
            language = "Hindi",
            releaseYear = 2020,
            playCount = 1
        ),
        Song(
            id = "loc_mard",
            title = "Mard",
            artist = "Masoom Sharma",
            album = "Haryanvi Hits",
            durationMs = 198_000L,
            contentUri = "https://cdn.example/mard_320.mp4",
            artworkUri = "https://img.example/mard.jpg",
            genre = "Haryanvi",
            mood = "Workout",
            language = "Haryanvi",
            releaseYear = 2024,
            playCount = 9,
            isFavorite = true
        ),
        Song(
            id = "loc_gypsy",
            title = "Balam Thanedar",
            artist = "Pranjal Dahiya, Dhanda Nyoliwala",
            album = "Haryanvi Club",
            durationMs = 205_000L,
            contentUri = "https://cdn.example/balam_320.mp4",
            artworkUri = "https://img.example/balam.jpg",
            genre = "Haryanvi",
            mood = "Party",
            language = "Haryanvi",
            releaseYear = 2023,
            playCount = 2
        ),
        Song(
            id = "loc_focus",
            title = "Calm Focus Piano",
            artist = "Yiruma",
            album = "Study Flow",
            durationMs = 210_000L,
            contentUri = "https://cdn.example/focus_320.mp4",
            artworkUri = "https://img.example/focus.jpg",
            genre = "Instrumental",
            mood = "Focus",
            language = "English",
            playCount = 0
        )
    )

    private val mockOnlineAdditions = listOf(
        Song(
            id = "on_chhaniwala",
            title = "Filter Shot",
            artist = "Gulzaar Chhaniwala",
            album = "Haryanvi Workout",
            durationMs = 214_000L,
            contentUri = "https://cdn.example/filter_320.mp4",
            artworkUri = "https://img.example/filter.jpg",
            genre = "Haryanvi",
            mood = "Workout",
            language = "Haryanvi"
        ),
        Song(
            id = "on_ve_kamleya",
            title = "Ve Kamleya",
            artist = "Arijit Singh, Shreya Ghoshal",
            album = "RRKPK",
            durationMs = 248_000L,
            contentUri = "https://cdn.example/kamleya_320.mp4",
            artworkUri = "https://img.example/kamleya.jpg",
            genre = "Bollywood Romance",
            mood = "Romance",
            language = "Hindi"
        )
    )

    private val sampleProfile = UserTasteProfile(
        artistAffinities = mapOf("arijit singh" to 0.9, "masoom sharma" to 0.8),
        moodAffinities = mapOf("Romance" to 0.85, "Workout" to 0.7),
        languageAffinities = mapOf("Hindi" to 0.8, "Haryanvi" to 0.6),
        likedSongIds = setOf("loc_kesariya", "loc_mard")
    )

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, SwarixDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MusicRepository(ctx, db.musicDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun feature1_savePlaylistWithSongs_persistsAllTracksToRoomDb() = runBlocking {
        val songsToSave = listOf(localCatalog[0], localCatalog[3], mockOnlineAdditions[0])
        val playlistId = repository.createPlaylistWithSongs(
            name = "Haryanvi + Bollywood Blend",
            description = "Created by Swarix AI",
            songs = songsToSave
        )
        assertTrue(playlistId > 0L)

        val persistedSongs = repository.getSongsForPlaylist(playlistId).first()
        assertEquals(3, persistedSongs.size)
        assertEquals(listOf("loc_kesariya", "loc_mard", "on_chhaniwala"), persistedSongs.map { it.id })

        val savedPlaylist = db.musicDao().getPlaylistById(playlistId)
        assertNotNull(savedPlaylist)
        assertTrue(savedPlaylist!!.isSmart)
        assertEquals("https://img.example/kesariya.jpg", savedPlaylist.coverUri)
    }

    @Test
    fun feature1And3_hinglishPromptFetchesOnlineAndRefinesPlaylist() = runBlocking {
        val turn1 = SwarixAiOrchestrator.processTurn(
            prompt = "Masoom Sharma jaise 5 Haryanvi gym songs banao",
            explicitBlendMode = AiBlendMode.AUTO,
            localCatalog = localCatalog,
            currentSong = localCatalog[3],
            recentlyPlayed = listOf(localCatalog[3]),
            favoriteSongs = localCatalog.filter { it.isFavorite },
            userProfile = sampleProfile,
            previousPlaylist = emptyList(),
            previousTitle = null,
            onlineSearch = { mockOnlineAdditions }
        )

        assertTrue(turn1.curatedTracks.isNotEmpty())
        assertTrue(turn1.curatedTracks.any { it.song.language == "Haryanvi" })

        // Follow-up refinement adding 2 more Bollywood songs or softening
        val prevSongs = turn1.curatedTracks.map { it.song }
        val turn2 = SwarixAiOrchestrator.processTurn(
            prompt = "Make this playlist slower and chill",
            explicitBlendMode = AiBlendMode.AUTO,
            localCatalog = localCatalog,
            currentSong = localCatalog[0],
            recentlyPlayed = listOf(localCatalog[0]),
            favoriteSongs = localCatalog.filter { it.isFavorite },
            userProfile = sampleProfile,
            previousPlaylist = prevSongs,
            previousTitle = turn1.playlistTitle
        )
        assertTrue(turn2.curatedTracks.isNotEmpty())
        assertTrue(turn2.curatedTracks.any { it.song.mood == "Chill" || it.song.mood == "Romance" })
    }

    @Test
    fun feature2_blendModesDistinguishFamiliarSimilarRecommendedAndMixBlend() = runBlocking {
        val familiarRes = SwarixAiOrchestrator.processTurn(
            prompt = "Give me my familiar songs",
            explicitBlendMode = AiBlendMode.FAMILIAR,
            localCatalog = localCatalog,
            currentSong = localCatalog[1],
            recentlyPlayed = listOf(localCatalog[0]),
            favoriteSongs = localCatalog.filter { it.isFavorite },
            userProfile = sampleProfile,
            previousPlaylist = emptyList(),
            previousTitle = null
        )
        assertTrue(familiarRes.curatedTracks.isNotEmpty())
        assertTrue(
            "Top familiar track should be a favorite/frequently played song",
            familiarRes.curatedTracks.first().song.isFavorite
        )

        val similarRes = SwarixAiOrchestrator.processTurn(
            prompt = "Songs similar to Kesariya",
            explicitBlendMode = AiBlendMode.SIMILAR,
            localCatalog = localCatalog + mockOnlineAdditions,
            currentSong = localCatalog[0],
            recentlyPlayed = emptyList(),
            favoriteSongs = emptyList(),
            userProfile = sampleProfile,
            previousPlaylist = emptyList(),
            previousTitle = null
        )
        assertTrue(similarRes.curatedTracks.isNotEmpty())
        assertTrue(similarRes.curatedTracks.any { it.reasonBadge.contains("Similar", true) || it.reasonBadge.contains("Sonic", true) })

        val blendRes = SwarixAiOrchestrator.processTurn(
            prompt = "Mix 50/50 familiar and new songs",
            explicitBlendMode = AiBlendMode.MIX_BLEND,
            localCatalog = localCatalog + mockOnlineAdditions,
            currentSong = localCatalog[0],
            recentlyPlayed = listOf(localCatalog[0]),
            favoriteSongs = localCatalog.filter { it.isFavorite },
            userProfile = sampleProfile,
            previousPlaylist = emptyList(),
            previousTitle = null
        )
        assertTrue(blendRes.curatedTracks.any { it.modeTag == AiBlendMode.FAMILIAR })
        assertTrue(blendRes.curatedTracks.any { it.modeTag == AiBlendMode.SIMILAR || it.modeTag == AiBlendMode.RECOMMENDED })
    }

    @Test
    fun feature4_copilotExecutesEqSleepTimerQueuePlayAndSaveActions() = runBlocking {
        val eqTurn = SwarixAiOrchestrator.processTurn(
            prompt = "Apply Bass Boost equalizer",
            explicitBlendMode = AiBlendMode.AUTO,
            localCatalog = localCatalog,
            currentSong = localCatalog[0],
            recentlyPlayed = emptyList(),
            favoriteSongs = emptyList(),
            userProfile = null,
            previousPlaylist = emptyList(),
            previousTitle = null
        )
        assertTrue(eqTurn.copilotAction is AiCopilotAction.ApplyEqualizer)

        val timerTurn = SwarixAiOrchestrator.processTurn(
            prompt = "Set 20 min sleep timer",
            explicitBlendMode = AiBlendMode.AUTO,
            localCatalog = localCatalog,
            currentSong = localCatalog[0],
            recentlyPlayed = emptyList(),
            favoriteSongs = emptyList(),
            userProfile = null,
            previousPlaylist = emptyList(),
            previousTitle = null
        )
        assertEquals(20, (timerTurn.copilotAction as AiCopilotAction.SetSleepTimer).minutes)

        val queueTurn = SwarixAiOrchestrator.processTurn(
            prompt = "Queue similar songs up next",
            explicitBlendMode = AiBlendMode.SIMILAR,
            localCatalog = localCatalog,
            currentSong = localCatalog[0],
            recentlyPlayed = emptyList(),
            favoriteSongs = emptyList(),
            userProfile = null,
            previousPlaylist = emptyList(),
            previousTitle = null
        )
        assertTrue(queueTurn.copilotAction is AiCopilotAction.PlayNextInQueue)

        // VoiceCommandManager & VoiceSearchEngine integration checks
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val voiceMgr = VoiceCommandManager(ctx)
        var captured: VoiceCommandResult? = null
        voiceMgr.processSpokenCommand("Haryanvi workout playlist banao", EqualizerState()) { captured = it }
        assertTrue(captured is VoiceCommandResult.AiCopilotQuery)

        val lyricVoice = VoiceSearchEngine.processVoiceQuery("Tu mera koi na hoke bhi kuch laage", localCatalog)
        assertTrue(lyricVoice.matchedSongs.any { it.id == "loc_apna" })
    }

    @Test
    fun feature5_timeAwareDaylistChangesAcrossDayAndBuildsActivityCards() {
        val morning = SmartPlaylistGenerator.generateTimeAwareDaylist(7, localCatalog, emptyList(), localCatalog.filter { it.isFavorite }, sampleProfile)
        val night = SmartPlaylistGenerator.generateTimeAwareDaylist(23, localCatalog, emptyList(), localCatalog.filter { it.isFavorite }, sampleProfile)

        assertTrue(morning.title.contains("Morning", ignoreCase = true))
        assertTrue(night.title.contains("Night", ignoreCase = true))
        assertTrue(morning.songs.isNotEmpty() && night.songs.isNotEmpty())

        val cards = SmartPlaylistGenerator.getOneTapActivityPrompts(19)
        assertEquals(4, cards.size)
        assertEquals("Evening Drive", cards.first().title)
    }

    @Test
    fun feature6And7_aiDjManagerScriptsAndLoreQaWorkCleanly() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dj = SwarixAiDjManager(ctx)

        // Default OFF leaves commentary silent
        dj.onTrackStarted(localCatalog[0], null, sampleProfile, isPlayingNow = true)
        assertEquals(null, dj.latestCommentary.value)

        // LOW/FULL generates dynamic DJ commentary script cleanly
        dj.setMode(AiDjMode.LOW)
        dj.onTrackStarted(localCatalog[0], localCatalog[1], sampleProfile, isPlayingNow = true)
        assertNotNull(dj.latestCommentary.value)
        assertTrue(dj.latestCommentary.value!!.contains("Kesariya"))

        dj.setMode(AiDjMode.OFF)
        assertEquals(null, dj.latestCommentary.value)
        assertFalse(dj.isSpeaking.value)

        // Feature 7: Artist / Song Q&A
        val lore = SwarixAiOrchestrator.processTurn(
            prompt = "Tell me about Kesariya and who sang it",
            explicitBlendMode = AiBlendMode.AUTO,
            localCatalog = localCatalog,
            currentSong = localCatalog[0],
            recentlyPlayed = emptyList(),
            favoriteSongs = emptyList(),
            userProfile = sampleProfile,
            previousPlaylist = emptyList(),
            previousTitle = null
        )
        assertTrue(lore.isLoreAnswer)
        assertTrue(lore.replyText.contains("Arijit Singh"))
        assertTrue(lore.curatedTracks.isNotEmpty())
    }
}
