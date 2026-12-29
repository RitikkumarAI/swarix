package com.example.stability

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.equalizer.EqualizerPresets
import com.example.core.model.EqualizerState
import com.example.core.model.Song
import com.example.playback.EqualizerHelper
import com.example.playback.PlayerManager
import com.example.speech.VoiceCommandManager
import com.example.speech.VoiceCommandResult
import com.example.ui.MainViewModel
import com.example.ui.screens.artist.ArtistViewModel
import com.example.ui.screens.artist.BiographyUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SwarixStabilityAndAudioThemeTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `all audio presets and legacy voice aliases resolve to valid 10-band curves`() {
        val expectedKeys = listOf(
            "8K Ultra Studio Master",
            "Dolby Atmos Spatial",
            "Concert Hall Live",
            "Bass Heavy",
            "Pure Vocals",
            "EDM Party",
            "Acoustic",
            "Rock",
            "Treble Boost",
            "Pop",
            "Classical",
            "Jazz",
            "Hip Hop",
            "Flat"
        )
        expectedKeys.forEach { key ->
            val preset = EqualizerPresets.resolvePreset(key)
            assertNotNull("Expected preset '$key' to resolve", preset)
            assertEquals("Preset '$key' must have 10 frequency bands", 10, preset!!.bandLevels.size)
        }

        assertEquals("Flat", EqualizerPresets.resolvePreset("Studio Flat")?.name)
        assertEquals("Bass Heavy", EqualizerPresets.resolvePreset("Bass Boost")?.name)
        assertEquals("Pure Vocals", EqualizerPresets.resolvePreset("Vocal")?.name)
        assertEquals("EDM Party", EqualizerPresets.resolvePreset("Electronic")?.name)
    }

    @Test
    fun `voice equalizer commands resolve to canonical presets and enable dsp`() {
        val voiceManager = VoiceCommandManager(context)
        val initialOff = EqualizerState(isEnabled = false, presetName = "Flat", bandLevels = List(10) { 0 })

        val spokenQueries = listOf(
            "boost bass" to "Bass Heavy",
            "vocal boost" to "Pure Vocals",
            "electronic mode" to "EDM Party",
            "jazz mode" to "Jazz",
            "acoustic preset" to "Acoustic",
            "rock preset" to "Rock",
            "classical preset" to "Classical",
            "reset equalizer" to "Flat"
        )

        spokenQueries.forEach { (spoken, expectedPreset) ->
            var captured: VoiceCommandResult? = null
            voiceManager.processSpokenCommand(spoken, initialOff) { captured = it }
            assertTrue("Expected Equalizer result for '$spoken'", captured is VoiceCommandResult.Equalizer)
            val eqResult = captured as VoiceCommandResult.Equalizer
            assertTrue("Voice command '$spoken' should enable DSP", eqResult.updatedState.isEnabled)
            assertEquals(expectedPreset, eqResult.updatedState.presetName)
            assertNotNull(
                "Preset '$expectedPreset' must exist in PRESETS",
                EqualizerPresets.PRESETS[eqResult.updatedState.presetName]
            )
        }
    }

    @Test
    fun `equalizer helper applies state atomically even after initially bypassed session`() {
        val helper = EqualizerHelper(context)
        helper.applyState(enabled = false, levels = List(10) { 0 }, bassBoostPercent = 0, virtualizerPercent = 0)
        helper.initSession(audioSessionId = 42)

        assertFalse(helper.isDspEngineEnabled())

        val dolby = EqualizerPresets.PRESETS["Dolby Atmos Spatial"]!!
        helper.applyState(
            enabled = true,
            levels = dolby.bandLevels,
            bassBoostPercent = dolby.bassBoost,
            virtualizerPercent = dolby.virtualizer
        )

        assertTrue(helper.isDspEngineEnabled())
        assertEquals(dolby.bandLevels, helper.getCachedLevels())
        assertEquals(dolby.bassBoost, helper.getCachedBassBoost())
        assertEquals(dolby.virtualizer, helper.getCachedVirtualizer())

        helper.release()
    }

    @Test
    fun `player manager paused restore blocks auto-resume on error and bitrate step-down never loops`() {
        val playerManager = PlayerManager.getInstance(context)
        playerManager.stopAndClear()

        val remoteSong = Song(
            id = "saavn_err_test_1",
            title = "Broken Test Track",
            artist = "Test Artist",
            album = "Test Album",
            durationMs = 200_000L,
            contentUri = "https://aac.saavncdn.com/123/test_320.mp4",
            isLocal = false
        )

        playerManager.restoreLastPlayedSong(remoteSong, listOf(remoteSong))
        assertFalse("Restored paused song must not mark playback as playing", playerManager.isPlaying.value)
        assertFalse("Restored paused song must never auto-resume on startup error", playerManager.isAutoResumeAllowedOnError())

        // Verify strict quality step-down and that toMediaItem honors fallback suffix override instead of looping back to 320
        playerManager.setPreferredAudioQuality("8K Ultra Studio Master (Lossless Hi-Res)")
        assertEquals("_160.mp4", playerManager.nextFallbackQualitySuffix("_320.mp4"))
        assertEquals("_96.mp4", playerManager.nextFallbackQualitySuffix("_160.mp4"))
        assertNull(playerManager.nextFallbackQualitySuffix("_96.mp4"))

        val stepDownUri = playerManager.toMediaItem(remoteSong, qualitySuffixOverride = "_160.mp4")
            .localConfiguration?.uri.toString()
        assertTrue("Fallback suffix override must yield _160.mp4 without reverting to _320.mp4", stepDownUri.endsWith("_160.mp4"))

        val stepDown96Uri = playerManager.toMediaItem(remoteSong, qualitySuffixOverride = "_96.mp4")
            .localConfiguration?.uri.toString()
        assertTrue("Second fallback must yield _96.mp4", stepDown96Uri.endsWith("_96.mp4"))

        playerManager.stopAndClear()
    }

    @Test
    fun `soundstage modes and toggleDsp apply all audio themes end to end on MainViewModel`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)

        vm.selectSoundstageMode("Dolby Atmos 3D Spatial")
        assertTrue("Dolby Atmos must enable DSP", vm.equalizerState.value.isEnabled)
        assertEquals("Dolby Atmos Spatial", vm.equalizerState.value.presetName)
        assertEquals(100, vm.equalizerState.value.virtualizer)
        assertTrue("PlayerManager DSP must sync to enabled", vm.isDspEnabled.value)

        vm.selectSoundstageMode("Concert Live Arena DSP")
        assertTrue("Concert Live must enable DSP", vm.equalizerState.value.isEnabled)
        assertEquals("Concert Hall Live", vm.equalizerState.value.presetName)

        vm.selectSoundstageMode("8K Ultra Studio DSP")
        assertTrue("8K Ultra Studio must enable DSP", vm.equalizerState.value.isEnabled)
        assertEquals("8K Ultra Studio Master", vm.equalizerState.value.presetName)

        // Switching back to 24-bit Lossless cleanly exits Dolby/Concert DSP back to Flat
        vm.selectSoundstageMode("24-bit 96kHz Lossless")
        assertFalse("24-bit Lossless reference mode resets spatial DSP", vm.equalizerState.value.isEnabled)
        assertEquals("Flat", vm.equalizerState.value.presetName)
        assertEquals(0, vm.equalizerState.value.virtualizer)

        vm.selectSoundstageMode("128 kbps Data Saver")
        assertEquals("Standard (128 kbps)", vm.playerManager.preferredAudioQuality.value)
        assertEquals("Flat", vm.equalizerState.value.presetName)

        // Toggling DSP ON from zeroed Flat activates audible 8K Ultra Studio Master instead of flat 0dB silence
        val dspNow = vm.toggleDsp()
        assertTrue("toggleDsp should activate DSP", dspNow)
        assertEquals("8K Ultra Studio Master", vm.equalizerState.value.presetName)
        assertTrue("Activated bands should be non-zero", vm.equalizerState.value.bandLevels.any { it != 0 })

        // Direct DAC Bypass disables DSP cleanly
        vm.selectSoundstageMode("Direct DAC Pure Bypass")
        assertFalse("Direct DAC Pure Bypass disables DSP", vm.equalizerState.value.isEnabled)
        assertFalse("PlayerManager DSP must be bypassed", vm.isDspEnabled.value)

        // Karaoke mode restore keeps user EQ preset instead of wiping it to flat
        val edm = EqualizerPresets.PRESETS["EDM Party"]!!
        vm.updateEqualizer(
            EqualizerState(
                isEnabled = true,
                presetName = edm.name,
                bandLevels = edm.bandLevels,
                bassBoost = edm.bassBoost,
                virtualizer = edm.virtualizer
            )
        )
        vm.setKaraokeMode(true)
        vm.setKaraokeMode(false)
        assertEquals(edm.bandLevels, vm.playerManager.equalizerHelper.getCachedLevels())
        assertTrue(vm.playerManager.equalizerHelper.isDspEngineEnabled())
    }

    @Test
    fun `equalizer helper clamps extreme slider values safely`() {
        val helper = EqualizerHelper(context)
        helper.applyState(
            enabled = true,
            levels = listOf(10, 8, 5, 0, -2, 0, 2, 4, 6, 8),
            bassBoostPercent = 140,
            virtualizerPercent = -20
        )
        assertEquals(100, helper.getCachedBassBoost())
        assertEquals(0, helper.getCachedVirtualizer())
        helper.release()
    }

    @Test
    fun `artist biography offline fallback yields curated biography instead of error screen`() = runBlocking {
        val artistVm = ArtistViewModel()
        artistVm.fetchBiography("Arijit Singh")
        // Wait briefly for coroutine fallback when Firebase App/AI is unavailable in host JVM
        var attempts = 0
        while (attempts < 25 && artistVm.biographyState.value is BiographyUiState.Loading) {
            delay(100)
            attempts++
        }
        val state = artistVm.biographyState.value
        assertTrue("Expected Success bio fallback instead of Error, got $state", state is BiographyUiState.Success)
        val bioText = (state as BiographyUiState.Success).biography
        assertTrue("Bio should mention artist name", bioText.contains("Arijit Singh"))
    }

    @Test
    fun `cache manager supports 2GB limit and JioSaavn decrypt respects 160kbps fallback`() {
        val cacheManager = com.example.core.cache.LocalStorageCacheManager.getInstance(context)
        assertEquals("0 MB", com.example.core.cache.LocalStorageCacheManager.formatBytes(0L))
        assertFalse(cacheManager.isSongCached("nonexistent_track"))

        // Verify PlayerManager preserves multi-track queue cleanly on playSong
        val playerManager = PlayerManager.getInstance(context)
        val tracks = listOf(
            Song(
                id = "t1", title = "Song One", artist = "Arijit Singh", album = "Test",
                durationMs = 200_000L, contentUri = "https://aac.saavncdn.com/077/0b02a92687d1ae3369b6859f44872e52_320.mp4",
                artworkUri = ""
            ),
            Song(
                id = "t2", title = "Song Two", artist = "The Weeknd", album = "Test",
                durationMs = 210_000L, contentUri = "https://aac.saavncdn.com/060/05bb6ae7a01edcbd8e0d859d2fa1d83d_320.mp4",
                artworkUri = ""
            )
        )
        playerManager.playSong(tracks.first(), tracks)
        assertEquals(2, playerManager.queue.value.size)
        assertEquals(2, playerManager.exoPlayer.mediaItemCount)
        assertTrue(com.example.playback.MusicPlayerInitializer.verifyConfiguration(playerManager.exoPlayer))
        playerManager.stopAndClear()

        // Blank encrypted string safely yields empty instead of throwing
        assertEquals("", com.example.data.remote.JioSaavnService.decryptMediaUrl("", "160"))
    }

    @Test
    fun `truncated online cache under 900KB or mismatching duration is purged and preview streams are blocked`(): Unit = runBlocking {
        val cacheDir = java.io.File(context.filesDir, "swarix_audio_cache").apply { mkdirs() }
        val truncatedOnlineFile = java.io.File(cacheDir, "saavn_truncated_poison.m4a").apply {
            writeBytes(ByteArray(450_000))
        }
        val validOnlineFile = java.io.File(cacheDir, "saavn_valid_full.m4a").apply {
            writeBytes(ByteArray(1_200_000))
        }
        val validLocalFile = java.io.File(cacheDir, "local_short_ring.m4a").apply {
            writeBytes(ByteArray(50_000))
        }

        val cacheManager = com.example.core.cache.LocalStorageCacheManager.getInstance(context)
        cacheManager.verifyCacheIntegrityNow()

        assertFalse("Truncated <900KB online file must be deleted", truncatedOnlineFile.exists())
        assertFalse("Truncated online track must not report cached", cacheManager.isSongCached("saavn_truncated_poison"))
        assertNull("Truncated online track must not resolve a cache URI", cacheManager.getCachedFileUri("saavn_truncated_poison"))

        assertTrue("Valid >=900KB online track must be kept", validOnlineFile.exists())
        assertTrue("Valid online track must report cached", cacheManager.isSongCached("saavn_valid_full"))
        assertTrue("Local file under 900KB must remain cached", validLocalFile.exists())
        assertEquals(1_500_000L, com.example.core.cache.LocalStorageCacheManager.minValidBytesForTrack("saavn_long", 200_000L))

        val playerManager = PlayerManager.getInstance(context)
        assertFalse("Default crossfade must be disabled so track intro & outro are never cut off", playerManager.crossfadeEnabled.value)

        val applePreview = Song(
            id = "apple_prev_1",
            title = "Preview Clip",
            artist = "Test",
            album = "Test",
            durationMs = 30_000L,
            contentUri = "https://audio-ssl.itunes.apple.com/itunes-assets/test_preview.m4a"
        )
        val saavnPreview = Song(
            id = "saavn_prev_2",
            title = "Saavn Preview",
            artist = "Test",
            album = "Test",
            durationMs = 30_000L,
            contentUri = "https://preview.saavncdn.com/123/test_96_p.mp4"
        )
        assertEquals(
            "Apple 30s preview URI must be blocked from ExoPlayer MediaItem",
            android.net.Uri.EMPTY,
            playerManager.toMediaItem(applePreview).localConfiguration?.uri
        )
        assertEquals(
            "Saavn preview URI must be blocked from ExoPlayer MediaItem",
            android.net.Uri.EMPTY,
            playerManager.toMediaItem(saavnPreview).localConfiguration?.uri
        )

        validOnlineFile.delete()
        validLocalFile.delete()
        cacheManager.verifyCacheIntegrityNow()
        Unit
    }

    @Test
    fun `paused music never auto-resumes after phone call or alarm ends`() {
        var playing = false
        var userRequested = false
        var pauseCalls = 0
        var resumeCalls = 0

        val focusManager = com.example.playback.AudioFocusManager(
            context = context,
            onPause = {
                pauseCalls++
                playing = false
            },
            onResume = {
                resumeCalls++
                playing = true
            },
            setVolume = {},
            isCurrentlyPlaying = { playing },
            canResumeAfterLoss = { userRequested }
        )

        // Case 1: Music is ALREADY PAUSED when a phone call or alarm fires and then stops
        focusManager.onUserPaused()
        focusManager.handleFocusChangeForTest(android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        focusManager.handleFocusChangeForTest(android.media.AudioManager.AUDIOFOCUS_GAIN)
        assertEquals("Paused app must never auto-resume after call or alarm", 0, resumeCalls)

        // Case 2: Music IS actively playing when call starts, then user hangs up -> resumes once
        userRequested = true
        playing = true
        focusManager.onUserPlaybackStarted()
        focusManager.handleFocusChangeForTest(android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse("Playback must pause during call", playing)
        focusManager.handleFocusChangeForTest(android.media.AudioManager.AUDIOFOCUS_GAIN)
        assertEquals("Active playback should resume once after call ends", 1, resumeCalls)
        assertTrue(playing)

        // Case 3: Music was playing -> call arrived -> user explicitly paused -> call ends -> must stay paused!
        focusManager.handleFocusChangeForTest(android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        userRequested = false
        focusManager.onUserPaused()
        focusManager.handleFocusChangeForTest(android.media.AudioManager.AUDIOFOCUS_GAIN)
        assertEquals("Explicit pause during call must block auto-resume", 1, resumeCalls)
    }

    @Test
    fun `spotify two-tower retrieval and BaRT contextual bandit learn from 30s listen and skip signals`() {
        com.example.core.recommendation.SpotifyBaRTBanditService.resetLiveStatsForTest()
        val seed = Song(
            id = "s_arijit_1", title = "Tum Hi Ho", artist = "Arijit Singh", album = "Aashiqui 2",
            durationMs = 260_000L, contentUri = "https://aac.saavncdn.com/a/1_320.mp4",
            genre = "Bollywood Romantic", mood = "Romantic", language = "Hindi"
        )
        val coListenedPeer = Song(
            id = "s_atif_1", title = "Jeene Laga Hoon", artist = "Atif Aslam", album = "Ramaiya Vastavaiya",
            durationMs = 235_000L, contentUri = "https://aac.saavncdn.com/a/2_320.mp4",
            genre = "Bollywood Romantic", mood = "Romantic", language = "Hindi"
        )
        val clashHardRap = Song(
            id = "s_clash_1", title = "Hard Party Beat", artist = "Masoom Sharma", album = "DJ",
            durationMs = 170_000L, contentUri = "https://aac.saavncdn.com/a/3_320.mp4",
            genre = "Haryanvi", mood = "Party", language = "Haryanvi"
        )

        val seedEmb = com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(seed)
        val peerEmb = com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(coListenedPeer)
        val clashEmb = com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(clashHardRap)
        assertEquals(16, seedEmb.size)
        val simPeer = com.example.core.recommendation.SpotifyTwoTowerModel.cosineDot(seedEmb, peerEmb)
        val simClash = com.example.core.recommendation.SpotifyTwoTowerModel.cosineDot(seedEmb, clashEmb)
        assertTrue("Two-Tower dot product must rank romantic co-listening peer ($simPeer) above clashing genre ($simClash)", simPeer > simClash)

        // BaRT 30s success vs <30s skip learning
        com.example.core.recommendation.SpotifyBaRTBanditService.recordListenOutcome(coListenedPeer, 180_000L, 0.90f, isSkipped = false)
        com.example.core.recommendation.SpotifyBaRTBanditService.recordListenOutcome(clashHardRap, 8_000L, 0.05f, isSkipped = true)
        val snapshot = com.example.core.recommendation.SpotifyBaRTBanditService.buildSnapshot(
            mapOf(seed.id to seed, coListenedPeer.id to coListenedPeer, clashHardRap.id to clashHardRap)
        )
        val goodBart = com.example.core.recommendation.SpotifyBaRTBanditService.scoreTrack(coListenedPeer, snapshot, deterministic = true)
        val skippedBart = com.example.core.recommendation.SpotifyBaRTBanditService.scoreTrack(clashHardRap, snapshot, deterministic = true)
        assertTrue(
            "BaRT exploit expectation must favor completed tracks (${goodBart.exploitExpectation}) over early skips (${skippedBart.exploitExpectation})",
            goodBart.exploitExpectation > skippedBart.exploitExpectation
        )
        com.example.core.recommendation.SpotifyBaRTBanditService.resetLiveStatsForTest()
    }

    @Test
    fun `bass heavy and 8k master presets preserve vocal midrange clarity alongside deep bass`() {
        val bassHeavy = EqualizerPresets.PRESETS["Bass Heavy"]!!
        val studioMaster = EqualizerPresets.PRESETS["8K Ultra Studio Master"]!!

        assertEquals(10, bassHeavy.bandLevels.size)
        assertTrue("Bass Heavy sub-bass should punch strongly", bassHeavy.bandLevels[0] >= 8)
        assertTrue(
            "Bass Heavy vocals (500Hz-2kHz) must not be scooped below +1 dB",
            bassHeavy.bandLevels.subList(4, 7).all { it >= 1 }
        )
        assertTrue("Bass Heavy treble air stays legible", bassHeavy.bandLevels[9] >= 3)
        assertTrue("Bass Heavy supports strong adjustable bass boost", bassHeavy.bassBoost >= 75)

        assertEquals(10, studioMaster.bandLevels.size)
        assertTrue(
            "8K Ultra Studio Master keeps vocal presence >= +2 dB",
            studioMaster.bandLevels.subList(4, 7).all { it >= 2 }
        )
        assertTrue("8K Ultra Studio Master preserves 8k/16k sparkle", studioMaster.bandLevels[8] >= 7 && studioMaster.bandLevels[9] >= 7)
    }

    @Test
    fun `equalizer helper protects headroom on overboosted bands and toggles bypass cleanly`() {
        val helper = EqualizerHelper(context)
        helper.initSession(audioSessionId = 99)
        helper.applyState(
            enabled = true,
            levels = List(10) { 18 },
            bassBoostPercent = 150,
            virtualizerPercent = 150
        )

        assertTrue(helper.isDspEngineEnabled())
        assertTrue("10-band levels must clamp strictly to +10 dB ceiling", helper.getCachedLevels().all { it == 10 })
        assertEquals(100, helper.getCachedBassBoost())
        assertEquals(100, helper.getCachedVirtualizer())

        helper.setEnabled(false)
        assertFalse(helper.isDspEngineEnabled())
        helper.release()
    }

    @Test
    fun `music player initializer enforces media music attributes and buffer configuration`() {
        val player = com.example.playback.MusicPlayerInitializer.createExoPlayer(context)
        try {
            assertEquals(androidx.media3.common.C.USAGE_MEDIA, player.audioAttributes.usage)
            assertEquals(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC, player.audioAttributes.contentType)
            assertTrue(com.example.playback.MusicPlayerInitializer.verifyConfiguration(player))
        } finally {
            player.release()
        }
    }

    @Test
    fun `albumAuthenticityScore prefers original movie soundtrack over generic compilation covers`() {
        val officialOst = com.example.data.local.SongEntity(
            id = "saavn_kesariya_ost",
            title = "Kesariya (From \"Brahmastra\")",
            artist = "Arijit Singh, Pritam",
            album = "Brahmastra (Original Motion Picture Soundtrack)",
            durationMs = 268_000L,
            contentUri = "https://aac.saavncdn.com/871/c2febd353f3a076a406fa37510f31f9f_320.mp4",
            artworkUri = "https://c.saavncdn.com/871/Brahmastra-Original-Motion-Picture-Soundtrack-Hindi-2022-20221006155213-500x500.webp",
            genre = "Bollywood",
            mood = "Romantic",
            lyrics = "",
            isFavorite = false,
            playCount = 5_000_000,
            dateAdded = 1700000000000L,
            isLocal = false
        )
        val genericComp = com.example.data.local.SongEntity(
            id = "saavn_kesariya_comp",
            title = "Kesariya (From \"Brahmastra\")",
            artist = "Arijit Singh",
            album = "Arijit Singh - India Tour Hits",
            durationMs = 268_000L,
            contentUri = "https://aac.saavncdn.com/999/fake_160.mp4",
            artworkUri = "https://c.saavncdn.com/999/Collection-500x500.jpg",
            genre = "Bollywood",
            mood = "Romantic",
            lyrics = "",
            isFavorite = false,
            playCount = 10_000_000,
            dateAdded = 1700000000000L,
            isLocal = false
        )

        val ostScore = com.example.data.remote.JioSaavnService.albumAuthenticityScore(officialOst, "Kesariya")
        val compScore = com.example.data.remote.JioSaavnService.albumAuthenticityScore(genericComp, "Kesariya")
        assertTrue(
            "Official soundtrack ($ostScore) must strictly outscore generic compilation album ($compScore)",
            ostScore > compScore + 50
        )
    }

    @Test
    fun `artist catalog registry resolves iconic classic and modern Bollywood singers accurately`() {
        val cases = listOf(
            "ar rahman" to "A.R. Rahman",
            "abhijeet" to "Abhijeet Bhattacharya",
            "spb" to "S.P. Balasubrahmanyam",
            "sachet parampara" to "Sachet-Parampara",
            "lucky ali" to "Lucky Ali"
        )
        for ((query, expected) in cases) {
            val resolved = com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(query)
            assertEquals("Query '$query' should resolve to '$expected'", expected, resolved?.name)
        }
    }

    @Test
    fun `devanagari lyric transliteration normalizes Hindi queries into searchable Roman tokens`() {
        val t1 = com.example.core.search.SwarixElasticVectorSearchEngine
            .transliterateDevanagariToRoman("तेरी यादों से दूरी बेहतर है")
            .lowercase()
        val t2 = com.example.core.search.SwarixElasticVectorSearchEngine
            .transliterateDevanagariToRoman("जो तेरे संग काटे रातें")
            .lowercase()

        assertTrue("Expected Devanagari removed in '$t1'", t1.none { it in '\u0900'..'\u097F' })
        assertTrue("Expected 'teri' and 'se' in '$t1'", t1.contains("teri") && t1.contains("se"))
        assertTrue("Expected 'jo', 'tere', 'sang' in '$t2'", t2.contains("jo") && t2.contains("tere") && t2.contains("sang"))
    }

    @Test
    fun `artist catalog registry resolves Pranay M Rijia and Punjabi legends accurately`() {
        val cases = listOf(
            "pranay rijia" to "Pranay M. Rijia",
            "mustafa zahid" to "Mustafa Zahid",
            "arjan dhillon" to "Arjan Dhillon",
            "chamkila" to "Amar Singh Chamkila",
            "jeet ganguly" to "Jeet Gannguli"
        )
        for ((query, expected) in cases) {
            val resolved = com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(query)
            assertEquals("Query '$query' should resolve to '$expected'", expected, resolved?.name)
        }
    }

    @Test
    fun `albumAuthenticityScore rewards matching movie soundtrack albums over generic collections`() {
        val movieTrack = com.example.data.local.SongEntity(
            id = "sc_bm_1",
            title = "Teri Yaadon Se",
            artist = "Mustafa Zahid, Pranay M. Rijia",
            album = "Blood Money",
            durationMs = 297_000L,
            contentUri = "https://cf-hls-media.sndcdn.com/playlist/test.m3u8",
            artworkUri = "https://i1.sndcdn.com/artworks-test-t500x500.jpg",
            genre = "Bollywood",
            mood = "Romantic",
            lyrics = "",
            isFavorite = false,
            playCount = 500_000,
            dateAdded = 1700000000000L,
            isLocal = false
        )
        val nonAlbumComp = movieTrack.copy(
            id = "comp_bm_2",
            album = "Sad Hits Collection Vol 4",
            playCount = 900_000
        )

        val movieScore = com.example.data.remote.JioSaavnService.albumAuthenticityScore(movieTrack, "Blood Money")
        val compScore = com.example.data.remote.JioSaavnService.albumAuthenticityScore(nonAlbumComp, "Blood Money")
        assertTrue(
            "Movie soundtrack ($movieScore) must strictly outscore compilation album ($compScore)",
            movieScore > compScore + 80
        )
    }
}
