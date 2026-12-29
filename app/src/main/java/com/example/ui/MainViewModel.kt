package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.BuildConfig
import com.example.core.updater.AppUpdateInfo
import com.example.core.updater.AppUpdateManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.model.Artist
import com.example.core.model.EqualizerState
import com.example.core.model.Playlist
import com.example.core.model.Song
import com.example.data.local.SwarixDatabase
import com.example.data.preferences.SwarixPreferences
import com.example.data.repository.MusicRepository
import com.example.playback.PlayerManager
import com.example.playback.RepeatMode
import com.example.ui.components.NavItem
import com.example.core.ai.AiBlendMode
import com.example.core.ai.AiCopilotAction
import com.example.core.ai.AiCuratedTrack
import com.example.core.ai.AiDjMode
import com.example.core.ai.SwarixAiDjManager
import com.example.core.ai.SwarixAiOrchestrator
import com.example.core.cache.CachedSongRecord
import com.example.core.cache.LocalStorageCacheManager
import com.example.core.equalizer.EqualizerPresets
import com.example.core.model.FriendActivity
import com.example.core.model.ListeningStats
import com.example.core.smartplaylist.DailyMix
import com.example.core.smartplaylist.SmartPlaylistGenerator
import com.example.core.recommendation.AutoplayService
import com.example.core.recommendation.InteractionEventType
import com.example.core.recommendation.RadioMode
import com.example.core.recommendation.RecommendationFeedbackService
import com.example.core.recommendation.RecommendationQualityMetrics
import com.example.core.recommendation.SmartQueueService
import com.example.core.recommendation.SmartRecommendationEngine
import com.example.core.recommendation.RecommendationFilter
import com.example.core.recommendation.UserTasteProfile
import com.example.core.recommendation.UserTasteProfileService
import com.example.data.local.SearchQueryEntity
import com.example.data.repository.MockFriendActivityRepository
import com.example.playback.HapticIntensity
import com.example.playback.SyncSessionManager
import com.example.ui.theme.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

enum class SubScreen {
    NONE,
    NOW_PLAYING,
    QUEUE,
    LYRICS,
    EQUALIZER,
    DOWNLOADS,
    PLAYLIST_DETAIL,
    STATS,
    MOOD_RADIO,
    CROSSFADE,
    SYNC_SESSION,
    ARTIST_PROFILE,
    DIAGNOSTICS
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _selectedArtist = MutableStateFlow<Pair<String, String>?>(null)
    val selectedArtist: StateFlow<Pair<String, String>?> = _selectedArtist.asStateFlow()

    private val _artistProfileSongs = MutableStateFlow<List<Song>>(emptyList())
    val artistProfileSongs: StateFlow<List<Song>> = _artistProfileSongs.asStateFlow()

    private val _artistProfileAlbums = MutableStateFlow<List<com.example.data.repository.ArtistAlbumItem>>(emptyList())
    val artistProfileAlbums: StateFlow<List<com.example.data.repository.ArtistAlbumItem>> = _artistProfileAlbums.asStateFlow()

    private val _artistProfilePlaylists = MutableStateFlow<List<com.example.data.repository.ArtistPlaylistBundle>>(emptyList())
    val artistProfilePlaylists: StateFlow<List<com.example.data.repository.ArtistPlaylistBundle>> = _artistProfilePlaylists.asStateFlow()

    private val _isLoadingArtistCatalog = MutableStateFlow(false)
    val isLoadingArtistCatalog: StateFlow<Boolean> = _isLoadingArtistCatalog.asStateFlow()

    private var artistFetchJob: Job? = null

    private val database = SwarixDatabase.getDatabase(application)
    private val repository = MusicRepository(application, database.musicDao())
    
    fun openArtistProfile(name: String, artwork: String) {
        val canonicalArtist = com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(name)
        val displayName = canonicalArtist?.name ?: name
        val initialArt = artwork.ifBlank { canonicalArtist?.artworkUri.orEmpty() }
        _selectedArtist.value = displayName to initialArt
        _activeSubScreen.value = SubScreen.ARTIST_PROFILE

        // Immediately show any locally cached songs matching this singer
        val initialMatches = (allSongs.value + _onlineSearchResults.value)
            .distinctBy { it.id }
            .filter { it.artist.contains(displayName, ignoreCase = true) }
        _artistProfileSongs.value = initialMatches
        _artistProfileAlbums.value = emptyList()
        _artistProfilePlaylists.value = emptyList()

        artistFetchJob?.cancel()
        artistFetchJob = viewModelScope.launch {
            _isLoadingArtistCatalog.value = true
            try {
                val bundle = repository.fetchArtistCompleteCatalog(displayName, maxSongs = 100)
                val mergedSongs = (bundle.songs + initialMatches).distinctBy { it.id }
                _artistProfileSongs.value = mergedSongs
                _artistProfileAlbums.value = bundle.albums
                _artistProfilePlaylists.value = bundle.playlists
                if (bundle.artworkUri.isNotBlank() && (_selectedArtist.value?.second.isNullOrBlank() || _selectedArtist.value?.second?.contains("unsplash") == true)) {
                    _selectedArtist.value = displayName to bundle.artworkUri
                }
            } catch (e: Exception) {
                Log.w("MainViewModel", "Failed to load complete catalog for $displayName: ${e.message}")
            } finally {
                _isLoadingArtistCatalog.value = false
            }
        }
    }

    fun openArtistAlbum(album: com.example.data.repository.ArtistAlbumItem, fallbackArtistName: String) {
        val albumPlaylist = Playlist(
            id = -2000L - kotlin.math.abs(album.id.hashCode() % 10000),
            name = album.title,
            description = "$fallbackArtistName • ${album.tracks.size} tracks",
            coverUri = album.artworkUri,
            trackCount = album.tracks.size
        )
        _selectedPlaylist.value = albumPlaylist
        _playlistSongs.value = album.tracks.ifEmpty {
            _artistProfileSongs.value.filter { it.album.equals(album.title, ignoreCase = true) }
        }
        _activeSubScreen.value = SubScreen.PLAYLIST_DETAIL
    }

    fun openRemotePlaylist(bundle: com.example.data.repository.ArtistPlaylistBundle) {
        _selectedPlaylist.value = bundle.playlist
        _playlistSongs.value = bundle.tracks
        _activeSubScreen.value = SubScreen.PLAYLIST_DETAIL
    }

    fun openSearchAlbum(album: com.example.data.repository.ArtistAlbumItem) {
        val albumPlaylist = Playlist(
            id = -2000L - kotlin.math.abs(album.id.hashCode() % 10000),
            name = album.title,
            description = "Movie / Album • ${if (album.tracks.isNotEmpty()) "${album.tracks.size} tracks" else "Loading movie tracks..."}",
            coverUri = album.artworkUri,
            trackCount = album.tracks.size
        )
        _selectedPlaylist.value = albumPlaylist
        _playlistSongs.value = album.tracks
        _activeSubScreen.value = SubScreen.PLAYLIST_DETAIL
        if (album.tracks.size < 3) {
            viewModelScope.launch {
                val fetched = repository.fetchAlbumById(album.id, album.title)
                if (fetched.isNotEmpty()) {
                    val merged = (album.tracks + fetched).distinctBy {
                        it.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "").ifBlank { it.id }
                    }
                    _playlistSongs.value = merged
                    _selectedPlaylist.value = albumPlaylist.copy(
                        description = "Movie / Album • ${merged.size} tracks",
                        trackCount = merged.size
                    )
                }
            }
        }
    }
    private val friendRepository = MockFriendActivityRepository()
    val preferences = SwarixPreferences(application)
    val aiCacheDataStore = com.example.data.preferences.AiMetadataCacheDataStore(application)
    val voiceCommandManager = com.example.speech.VoiceCommandManager(application)
    val aiDjManager = SwarixAiDjManager(application)
    val batteryMonitor = com.example.core.battery.BatteryMonitor(application)
    val playerManager = PlayerManager.getInstance(application)
    val cacheManager = LocalStorageCacheManager.getInstance(application)

    val cachedSongIds: StateFlow<Set<String>> = cacheManager.cachedSongIds
    val cachedRecords: StateFlow<Map<String, CachedSongRecord>> = cacheManager.cachedRecords
    val totalCacheSizeBytes: StateFlow<Long> = cacheManager.totalCacheSizeBytes
    val isDownloadingSongIds: StateFlow<Set<String>> = cacheManager.isDownloading

    val allSongs: StateFlow<List<Song>> = repository.allSongs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteSongs: StateFlow<List<Song>> = repository.favoriteSongs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cachedSongs: StateFlow<List<Song>> = combine(allSongs, cachedSongIds) { songs, ids ->
        songs.filter { ids.contains(it.id) || it.isLocal }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyPlayed: StateFlow<List<Song>> = repository.recentlyPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlists: StateFlow<List<Playlist>> = repository.allPlaylists
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val topArtistsSpotlight: StateFlow<List<Artist>> = recentlyPlayed.combine(allSongs) { recent, all ->
        recent.take(10).map { it.artist }.distinct().map { artistName ->
            val cleanPrimary = artistName.split(",", "&", "feat.", "ft.").firstOrNull()?.trim().orEmpty().ifBlank { artistName }
            val songs = all.filter { it.artist.contains(cleanPrimary, ignoreCase = true) }
            val cachedPortrait = com.example.data.remote.JioSaavnService.getCachedArtistPortrait(cleanPrimary)
            Artist(
                name = cleanPrimary,
                songCount = songs.size.coerceAtLeast(1),
                artworkUri = cachedPortrait
            )
        }.distinctBy { it.name.lowercase() }.take(8)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val friendActivity: StateFlow<List<FriendActivity>> = friendRepository.getFriendActivity()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isSyncSessionActive = SyncSessionManager.isSyncSessionActive
    val sharedQueue = SyncSessionManager.sharedQueue
    val currentSyncSong = SyncSessionManager.currentSyncSong

    val listeningStats: StateFlow<ListeningStats> = repository.getListeningStats()

        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            ListeningStats(1420, 48, listOf("Arijit Singh" to 14, "Jasleen Royal" to 10), emptyList(), 7)
        )

    val currentSong: StateFlow<Song?> = playerManager.currentSong
    val isPlaying: StateFlow<Boolean> = playerManager.isPlaying
    val isDspEnabled: StateFlow<Boolean> = playerManager.isDspEnabled
    val currentPositionMs: StateFlow<Long> = playerManager.currentPositionMs
    val durationMs: StateFlow<Long> = playerManager.durationMs
    val queue: StateFlow<List<Song>> = playerManager.queue
    val queueIndex: StateFlow<Int> = playerManager.queueIndex
    val isShuffle: StateFlow<Boolean> = playerManager.isShuffle
    val repeatMode: StateFlow<RepeatMode> = playerManager.repeatMode
    val sleepTimerMinutesRemaining: StateFlow<Int> = playerManager.sleepTimerMinutesRemaining
    val sleepTimerSecondsRemaining: StateFlow<Int> = playerManager.sleepTimerSecondsRemaining
    val isSleepTimerActive: StateFlow<Boolean> = playerManager.isSleepTimerActive
    val isSleepTimerFading: StateFlow<Boolean> = playerManager.isSleepTimerFading
    val sleepTimerFadeSeconds: StateFlow<Int> = playerManager.sleepTimerFadeSeconds

    val themeMode: StateFlow<ThemeMode> = preferences.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.DARK)

    val audioQuality: StateFlow<String> = preferences.audioQuality
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "8K Ultra Studio Master (Lossless Hi-Res)")

    val soundstageMode: StateFlow<String> = preferences.soundstageMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "24-bit 96kHz Lossless")

    val userName: StateFlow<String> = preferences.userName
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Ritik Kumar")

    val userAvatar: StateFlow<String> = preferences.userAvatar
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200&auto=format&fit=crop&q=80")

    fun updateUserProfile(name: String, avatar: String) {
        viewModelScope.launch {
            if (name.isNotBlank()) preferences.setUserName(name.trim())
            if (avatar.isNotBlank()) preferences.setUserAvatar(avatar.trim())
        }
    }

    val onboardingDone: StateFlow<Boolean> = preferences.onboardingDone
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val crossfadeEnabled: StateFlow<Boolean> = preferences.crossfadeEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val crossfadeSeconds: StateFlow<Int> = preferences.crossfadeSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 5)

    val appleAutomixEnabled: StateFlow<Boolean> = preferences.appleAutomixEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val appleAutomixSeconds: StateFlow<Int> = preferences.appleAutomixSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 10)

    val isAutomixBlending: StateFlow<Boolean> = playerManager.isAutomixBlending
    val automixIncomingTitle: StateFlow<String?> = playerManager.automixIncomingTitle

    val gaplessPlayback: StateFlow<Boolean> = preferences.gaplessPlayback
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val language: StateFlow<String> = preferences.language
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "en")

    val region: StateFlow<String> = preferences.region
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Global")

    val batterySaverEnabled: StateFlow<Boolean> = preferences.batterySaverEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val batteryLevel: StateFlow<Int> = batteryMonitor.batteryLevel
    val isLowBattery: StateFlow<Boolean> = batteryMonitor.isLowBattery
    val isBatterySaverEngaged: StateFlow<Boolean> = batteryMonitor.isBatterySaverEngaged

    val offlineModeEnabled: StateFlow<Boolean> = preferences.offlineModeEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val filteredSongs: StateFlow<List<Song>> = combine(allSongs, offlineModeEnabled) { songs, offlineMode ->
        if (offlineMode) songs.filter { it.isLocal } else songs
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _equalizerState = MutableStateFlow(EqualizerState())
    val equalizerState: StateFlow<EqualizerState> = _equalizerState.asStateFlow()

    // Navigation state
    private val _currentTab = MutableStateFlow(NavItem.HOME)
    val currentTab: StateFlow<NavItem> = _currentTab.asStateFlow()

    private val _activeSubScreen = MutableStateFlow(SubScreen.NONE)
    val activeSubScreen: StateFlow<SubScreen> = _activeSubScreen.asStateFlow()

    private val _selectedPlaylist = MutableStateFlow<Playlist?>(null)
    val selectedPlaylist: StateFlow<Playlist?> = _selectedPlaylist.asStateFlow()

    private val _playlistSongs = MutableStateFlow<List<Song>>(emptyList())
    val playlistSongs: StateFlow<List<Song>> = _playlistSongs.asStateFlow()

    val userMoods: StateFlow<Set<String>> = preferences.userMoods
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), setOf("Chill", "Romance", "Focus"))

    val audioNormalizationEnabled: StateFlow<Boolean> = preferences.audioNormalizationEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val smartAutoplayEnabled: StateFlow<Boolean> = preferences.smartAutoplayEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val personalizationEnabled: StateFlow<Boolean> = preferences.personalizationEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val explorationRatePct: StateFlow<Int> = preferences.explorationRatePct
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 30)

    val preferredLanguages: StateFlow<Set<String>> = preferences.preferredLanguages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val dislikedSongIds: StateFlow<Set<String>> = repository.dislikedSongIds
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    private val _userTasteProfile = MutableStateFlow(UserTasteProfile())
    val userTasteProfile: StateFlow<UserTasteProfile> = _userTasteProfile.asStateFlow()

    private val _recommendationMetrics = MutableStateFlow(RecommendationQualityMetrics())
    val recommendationMetrics: StateFlow<RecommendationQualityMetrics> = _recommendationMetrics.asStateFlow()

    private var contextUpdateJob: Job? = null

    val customPresetsJson: StateFlow<String> = preferences.customPresetsJson
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "{}")

    val customPresets: StateFlow<Map<String, com.example.core.equalizer.EqualizerPresets.PresetDefinition>> = customPresetsJson.map { json ->
        deserializeCustomPresets(json)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _isBatchDownloading = MutableStateFlow(false)
    val isBatchDownloading: StateFlow<Boolean> = _isBatchDownloading.asStateFlow()

    private val _batchDownloadProgress = MutableStateFlow<Pair<Int, Int>>(0 to 0)
    val batchDownloadProgress: StateFlow<Pair<Int, Int>> = _batchDownloadProgress.asStateFlow()

    private val _dailyMixes = MutableStateFlow<List<DailyMix>>(emptyList())
    val dailyMixes: StateFlow<List<DailyMix>> = _dailyMixes.asStateFlow()

    private val _recommendedForYou = MutableStateFlow<List<Song>>(emptyList())
    val recommendedForYou: StateFlow<List<Song>> = _recommendedForYou.asStateFlow()

    private val _timeAwareDaylist = MutableStateFlow<DailyMix?>(null)
    val timeAwareDaylist: StateFlow<DailyMix?> = _timeAwareDaylist.asStateFlow()

    data class AiChatMessageState(
        val id: String = java.util.UUID.randomUUID().toString(),
        val senderIsUser: Boolean,
        val text: String,
        val curatedTracks: List<AiCuratedTrack> = emptyList(),
        val suggestedPlaylistTitle: String = "",
        val actionLabel: String? = null,
        val isLoreAnswer: Boolean = false
    )

    private val _aiChatMessages = MutableStateFlow(
        listOf(
            AiChatMessageState(
                senderIsUser = false,
                text = "नमस्ते Ritik! मैं आपका Swarix AI Copilot & DJ हूँ। कोई भी मूड, सिंगर (Bollywood / Haryanvi / Punjabi / Global), या गाने की लिरिक्स बोलें — मैं आपके Recommended, Similar और Familiar गानों के आधार पर तुरंत प्लेलिस्ट बनाऊँगा या सीधे प्ले करूँगा।"
            )
        )
    )
    val aiChatMessages: StateFlow<List<AiChatMessageState>> = _aiChatMessages.asStateFlow()

    private val _isAiProcessing = MutableStateFlow(false)
    val isAiProcessing: StateFlow<Boolean> = _isAiProcessing.asStateFlow()

    private val _selectedAiBlendMode = MutableStateFlow(AiBlendMode.AUTO)
    val selectedAiBlendMode: StateFlow<AiBlendMode> = _selectedAiBlendMode.asStateFlow()

    val aiDjMode: StateFlow<AiDjMode> = aiDjManager.mode
    val aiDjCommentary: StateFlow<String?> = aiDjManager.latestCommentary
    val isAiDjSpeaking: StateFlow<Boolean> = aiDjManager.isSpeaking
    private var lastAiDjAnnouncedSongId: String? = null
    private var lastAiPlaylistTitle: String? = null
    private var lastAiPlaylistSongs: List<Song> = emptyList()

    private val _playbackStatusMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val playbackStatusMessage: SharedFlow<String> = _playbackStatusMessage.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.initializeCatalogIfEmpty()
            refreshUserTasteProfile()
            refreshQualityMetrics()
            // Schedule periodic AI metadata enrichment only (never run unthrottled retries on cold launch)
            com.example.workers.MetadataEnrichmentWorker.schedulePeriodic(application)
            // Fetch live Global + India charts after initial UI settles
            launch(Dispatchers.IO) {
                delay(3_500L)
                repository.refreshLiveChartsCatalog()
            }
        }

        playerManager.onPlaybackStartRecorded = { song, source ->
            viewModelScope.launch {
                repository.insertSong(song)
                repository.recordPlaybackStart(song, source)
                refreshUserTasteProfile()
            }
        }

        playerManager.onPlaybackEventRecorded = { song, durationMs, completionPercent, isSkipped, source, previousSongId ->
            viewModelScope.launch {
                repository.recordPlayback(
                    songId = song.id,
                    durationListenedMs = durationMs,
                    completionPercent = completionPercent,
                    isSkipped = isSkipped,
                    source = source,
                    previousSongId = previousSongId
                )
                com.example.core.recommendation.SpotifyBaRTBanditService.recordListenOutcome(
                    song = song,
                    durationListenedMs = durationMs,
                    completionPercent = completionPercent,
                    isSkipped = isSkipped
                )
                refreshUserTasteProfile()
                refreshQualityMetrics()
            }
        }

        // Do not duplicate DB writes via legacy onSongPlaybackCompleted since onPlaybackEventRecorded handles natural ends cleanly.
        playerManager.onSongPlaybackCompleted = null

        playerManager.onAutoplayNeeded = { lastSong ->
            AutoplayService.generateNextAutoplayBatch(
                lastSong = lastSong,
                localCatalog = allSongs.value,
                musicDao = repository.getMusicDao(),
                sessionHistory = playerManager.getSessionHistory(),
                upcomingQueueIds = playerManager.queue.value.map { it.id }.toSet(),
                preferredMoods = userMoods.value,
                preferredLanguages = preferredLanguages.value,
                personalizationEnabled = personalizationEnabled.value,
                explorationRatePct = explorationRatePct.value,
                limit = 8,
                onInsertOnlineSongs = { online ->
                    repository.insertSongs(online)
                }
            )
        }

        viewModelScope.launch {
            preferences.migrateHeadroomForStabilityIfNeeded()
            val savedEq = preferences.equalizerStateFlow.firstOrNull()
            if (savedEq != null) {
                _equalizerState.value = savedEq
                playerManager.applyEqualizerState(
                    enabled = savedEq.isEnabled,
                    bandLevels = savedEq.bandLevels,
                    bassBoost = savedEq.bassBoost,
                    virtualizer = savedEq.virtualizer
                )
            }
        }

        viewModelScope.launch {
            preferences.audioQuality.collect { quality ->
                playerManager.setPreferredAudioQuality(quality)
            }
        }

        viewModelScope.launch {
            preferences.smartAutoplayEnabled.collect { enabled ->
                playerManager.setSmartAutoplayEnabled(enabled)
            }
        }

        viewModelScope.launch {
            preferences.audioNormalizationEnabled.collect { enabled ->
                playerManager.setAudioNormalizationEnabled(enabled)
            }
        }

        viewModelScope.launch {
            crossfadeEnabled.collect { enabled ->
                playerManager.setCrossfade(enabled, crossfadeSeconds.value)
            }
        }

        viewModelScope.launch {
            crossfadeSeconds.collect { seconds ->
                playerManager.setCrossfade(crossfadeEnabled.value, seconds)
            }
        }

        viewModelScope.launch {
            preferences.appleAutomixEnabled.collect { enabled ->
                playerManager.setAppleAutomix(enabled, playerManager.appleAutomixSeconds.value)
            }
        }

        viewModelScope.launch {
            preferences.appleAutomixSeconds.collect { seconds ->
                playerManager.setAppleAutomix(playerManager.appleAutomixEnabled.value, seconds)
            }
        }

        aiDjManager.onDuckPlaybackVolume = { vol ->
            try {
                playerManager.exoPlayer.volume = vol.coerceIn(0.15f, 1.0f)
            } catch (_: Throwable) {
            }
        }

        viewModelScope.launch {
            preferences.aiDjMode.collect { mode ->
                aiDjManager.setMode(mode)
            }
        }

        viewModelScope.launch {
            recentlyPlayed.collect { recentList ->
                if (recentList.isNotEmpty() && playerManager.currentSong.value == null) {
                    playerManager.restoreLastPlayedSong(recentList.first(), recentList)
                }
            }
        }

        viewModelScope.launch {
            gaplessPlayback.collect { enabled ->
                playerManager.setGaplessPlayback(enabled)
            }
        }

        viewModelScope.launch {
            checkForAppUpdates()
        }

        viewModelScope.launch {
            combine(
                allSongs,
                recentlyPlayed,
                favoriteSongs,
                userMoods,
                _userTasteProfile
            ) { songs, recent, favs, moods, profile ->
                val mixes = SmartPlaylistGenerator.generateDailyMixes(
                    allSongs = songs,
                    recentlyPlayed = recent,
                    favoriteSongs = favs,
                    preferredMoods = moods,
                    userProfile = profile
                )
                val currentHour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                val daylist = if (songs.isNotEmpty()) {
                    SmartPlaylistGenerator.generateTimeAwareDaylist(
                        hour = currentHour,
                        allSongs = songs,
                        recentlyPlayed = recent,
                        favoriteSongs = favs,
                        userProfile = profile
                    )
                } else null
                val homeRecs = if (songs.isEmpty()) {
                    emptyList()
                } else {
                    SmartRecommendationEngine.getPersonalizedRecommendations(
                        pool = songs,
                        userProfile = profile,
                        sessionHistory = recent,
                        personalizationEnabled = personalizationEnabled.value,
                        limit = 10
                    )
                }
                Triple(mixes, homeRecs, daylist)
            }.flowOn(Dispatchers.Default)
                .collect { (mixes, homeRecs, daylist) ->
                    _dailyMixes.value = mixes
                    _recommendedForYou.value = homeRecs
                    _timeAwareDaylist.value = daylist
                }
        }

        viewModelScope.launch {
            currentSong.collect { song ->
                if (song != null && _equalizerState.value.isAutoGenreEnabled) {
                    val adapted = EqualizerPresets.autoTuneForSong(song, _equalizerState.value)
                    updateEqualizer(adapted)
                }
                if (song != null && song.id != lastAiDjAnnouncedSongId && isPlaying.value) {
                    lastAiDjAnnouncedSongId = song.id
                    aiDjManager.onTrackStarted(
                        song = song,
                        previousSong = recentlyPlayed.value.getOrNull(1),
                        userProfile = _userTasteProfile.value,
                        isPlayingNow = isPlaying.value
                    )
                }
            }
        }

        viewModelScope.launch {
            isPlaying.collect { playing ->
                if (!playing) {
                    aiDjManager.stopSpeaking()
                }
            }
        }

        viewModelScope.launch {
            favoriteSongs.collect { favs ->
                if (_selectedPlaylist.value?.id == -1L) {
                    _playlistSongs.value = favs
                    _selectedPlaylist.value = _selectedPlaylist.value?.copy(trackCount = favs.size)
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            val songs = allSongs.first { it.isNotEmpty() }
            aiCacheDataStore.seedInitialCacheIfEmpty(songs)
        }

        viewModelScope.launch {
            batterySaverEnabled.collect { userPrefEnabled ->
                batteryMonitor.setManualBatterySaver(userPrefEnabled)
            }
        }

        viewModelScope.launch {
            batteryMonitor.isBatterySaverEngaged.collect { engaged ->
                playerManager.bassHapticEngine.setBatterySaverSuspension(engaged)
                com.example.workers.MetadataEnrichmentWorker.configureBatterySaverConstraints(application, engaged)
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            com.example.workers.ProactiveSyncWorker.schedule(application)
            com.example.workers.RoomToFirestoreSyncWorker.schedule(application)
            com.example.workers.PlaylistCleanupWorker.schedule(application)
        }
    }

    suspend fun getSongRadioRecommendations(
        song: Song,
        filter: RecommendationFilter = RecommendationFilter.ALL
    ): List<Song> {
        val local = allSongs.value
        val sessionHist = playerManager.getSessionHistory()
        val recent50 = repository.getRecentHistorySongIds(50)
        val profile = if (personalizationEnabled.value) {
            repository.getUserTasteProfile(local, userMoods.value, preferredLanguages.value)
        } else null

        val online = try {
            SmartRecommendationEngine.fetchOnlineRadio(
                baseSong = song,
                limit = 16,
                sessionHistory = sessionHist,
                userProfile = profile
            )
        } catch (_: Exception) {
            emptyList()
        }

        if (online.isNotEmpty()) {
            repository.insertSongs(online)
        }

        val combined = (local + online).distinctBy { it.id }
        val dao = repository.getMusicDao()
        val historyEntities = if (personalizationEnabled.value) dao.getRecentHistoryEntities(limit = 200) else emptyList()
        val interactions = if (personalizationEnabled.value) dao.getRecentInteractions(limit = 300) else emptyList()
        val feedbackEvents = if (personalizationEnabled.value) dao.getRecentRecommendationFeedback(limit = 300) else emptyList()
        val crossRefs = dao.getAllPlaylistCrossRefs()
        val transitions = dao.getAllRecentTransitions(300)
        val collabScores = com.example.core.recommendation.CollaborativeFilteringService.computeCollaborativeScores(
            pool = combined,
            seedSong = song,
            userProfile = profile,
            historyEntities = historyEntities,
            interactions = interactions,
            playlistCrossRefs = crossRefs,
            personalizationEnabled = personalizationEnabled.value
        )
        val seqScores = com.example.core.recommendation.SequentialRecommendationService.computeSequentialScores(
            currentSong = song,
            pool = combined,
            transitions = transitions,
            sessionHistory = sessionHist
        )
        val coOccurScores = com.example.core.recommendation.CollaborativeFilteringService.computeItemCoOccurrenceScores(
            pool = combined,
            seedSong = song,
            playlistCrossRefs = crossRefs
        )
        val twoTowerScores = com.example.core.recommendation.SpotifyTwoTowerModel.scoreCandidatesByTwoTower(
            candidates = combined,
            currentSong = song,
            sessionHistory = sessionHist,
            userProfile = profile,
            personalizationEnabled = personalizationEnabled.value
        )
        val bartSnapshot = com.example.core.recommendation.SpotifyBaRTBanditService.buildSnapshot(
            songMap = combined.associateBy { it.id },
            historyEntities = historyEntities,
            feedbackEvents = feedbackEvents
        )
        val context = com.example.core.recommendation.RecommendationContext(
            currentSong = song,
            sessionHistory = sessionHist,
            recentHistory50Ids = recent50,
            upcomingQueueIds = playerManager.queue.value.map { it.id }.toSet(),
            recentArtistNames = sessionHist.takeLast(2).reversed().map { it.artist },
            recentAlbumNames = sessionHist.takeLast(3).reversed().map { it.album },
            userProfile = profile,
            filter = filter,
            radioMode = RadioMode.SONG_RADIO,
            explicitPreferredLanguages = preferredLanguages.value,
            personalizationEnabled = personalizationEnabled.value,
            collaborativeScores = collabScores,
            sequentialScores = seqScores,
            playlistCoOccurrenceScores = coOccurScores,
            twoTowerScores = twoTowerScores,
            bartBanditSnapshot = bartSnapshot
        )
        return SmartRecommendationEngine.recommendForContext(combined, context, limit = 10)
    }

    fun refreshUserTasteProfile() {
        viewModelScope.launch(Dispatchers.Default) {
            if (personalizationEnabled.value) {
                val p = repository.getUserTasteProfile(
                    allSongs = allSongs.value,
                    preferredMoods = userMoods.value,
                    preferredLanguages = preferredLanguages.value
                )
                _userTasteProfile.value = p
            } else {
                _userTasteProfile.value = UserTasteProfile()
            }
        }
    }

    fun refreshQualityMetrics() {
        viewModelScope.launch(Dispatchers.Default) {
            _recommendationMetrics.value = repository.getQualityMetrics(allSongs.value)
        }
    }

    fun dislikeSong(song: Song) {
        _recommendedForYou.value = _recommendedForYou.value.filterNot { it.id == song.id }
        com.example.core.recommendation.SpotifyBaRTBanditService.recordExplicitSignal(song, positive = false, magnitude = 3.0)
        viewModelScope.launch {
            val isNowDisliked = repository.toggleDislike(song)
            if (isNowDisliked) {
                playerManager.removeSongIdFromUpcomingQueue(song.id)
                if (playerManager.currentSong.value?.id == song.id) {
                    playerManager.playNext()
                }
            }
            refreshUserTasteProfile()
        }
    }

    fun recordRecommendationClicked(seedSongId: String, recommendedSong: Song, filterMode: String = "ALL") {
        com.example.core.recommendation.SpotifyBaRTBanditService.recordExplicitSignal(recommendedSong, positive = true, magnitude = 1.0)
        viewModelScope.launch(Dispatchers.IO) {
            repository.logRecommendationFeedback(
                seedSongId = seedSongId,
                recommendedSongId = recommendedSong.id,
                action = "CLICKED",
                filterMode = filterMode
            )
        }
    }

    fun refreshRecommendedForYou() {
        viewModelScope.launch(Dispatchers.Default) {
            val songs = allSongs.value
            if (songs.isEmpty()) return@launch
            val fresh = SmartRecommendationEngine.getPersonalizedRecommendations(
                pool = songs,
                userProfile = _userTasteProfile.value,
                sessionHistory = recentlyPlayed.value,
                personalizationEnabled = personalizationEnabled.value,
                limit = 10
            )
            if (fresh.isNotEmpty()) {
                _recommendedForYou.value = fresh
            }
        }
    }

    fun recordShareSong(song: Song) {
        viewModelScope.launch {
            repository.recordInteractionEvent(song, eventType = InteractionEventType.SHARE, source = "SHARE_SHEET")
        }
    }

    fun setPersonalizationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setPersonalizationEnabled(enabled)
            UserTasteProfileService.invalidateCache()
            refreshUserTasteProfile()
        }
    }

    fun setExplorationRatePct(pct: Int) {
        viewModelScope.launch {
            preferences.setExplorationRatePct(pct)
        }
    }

    fun selectTab(tab: NavItem) {
        _currentTab.value = tab
        _activeSubScreen.value = SubScreen.NONE
    }

    val recentSearches: StateFlow<List<String>> = repository.getRecentSearches()
        .map { it.map { q -> q.query } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _onlineSearchResults = MutableStateFlow<List<Song>>(emptyList())
    val onlineSearchResults: StateFlow<List<Song>> = _onlineSearchResults.asStateFlow()

    private val _onlineSearchPlaylists = MutableStateFlow<List<com.example.data.repository.ArtistPlaylistBundle>>(emptyList())
    val onlineSearchPlaylists: StateFlow<List<com.example.data.repository.ArtistPlaylistBundle>> = _onlineSearchPlaylists.asStateFlow()

    private val _onlineSearchAlbums = MutableStateFlow<List<com.example.data.repository.ArtistAlbumItem>>(emptyList())
    val onlineSearchAlbums: StateFlow<List<com.example.data.repository.ArtistAlbumItem>> = _onlineSearchAlbums.asStateFlow()

    private val _isSearchingOnline = MutableStateFlow(false)
    val isSearchingOnline: StateFlow<Boolean> = _isSearchingOnline.asStateFlow()

    private var onlineSearchJob: Job? = null

    fun search(query: String) {
        onlineSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length >= 2) {
            onlineSearchJob = viewModelScope.launch {
                _isSearchingOnline.value = true
                delay(320)
                try {
                    repository.insertSearchQuery(SearchQueryEntity(trimmed))
                    val detailed = repository.searchOnlineDetailed(trimmed)
                    _onlineSearchResults.value = detailed.songs
                    _onlineSearchPlaylists.value = detailed.playlists
                    _onlineSearchAlbums.value = detailed.albums
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Online search failed", e)
                } finally {
                    _isSearchingOnline.value = false
                }
            }
        } else {
            _onlineSearchResults.value = emptyList()
            _onlineSearchPlaylists.value = emptyList()
            _onlineSearchAlbums.value = emptyList()
            _isSearchingOnline.value = false
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            repository.clearSearchQueries()
        }
    }

    fun openSubScreen(screen: SubScreen) {
        _activeSubScreen.value = screen
    }

    fun closeSubScreen() {
        _activeSubScreen.value = SubScreen.NONE
    }

    private var playlistLoadJob: kotlinx.coroutines.Job? = null

    fun openPlaylist(playlist: Playlist) {
        _selectedPlaylist.value = playlist
        playlistLoadJob?.cancel()
        playlistLoadJob = viewModelScope.launch {
            repository.getSongsForPlaylist(playlist.id).collect { songs ->
                _playlistSongs.value = songs.ifEmpty { allSongs.value.take(6) }
            }
        }
        _activeSubScreen.value = SubScreen.PLAYLIST_DETAIL
    }

    fun openLikedSongs() {
        val likedPlaylist = Playlist(
            id = -1L,
            name = "Liked Songs",
            description = "Auto-synced favorite tracks in your library",
            trackCount = favoriteSongs.value.size,
            coverUri = "https://images.unsplash.com/photo-1518609878373-06d740f60d8b?w=500&auto=format&fit=crop&q=80"
        )
        _selectedPlaylist.value = likedPlaylist
        _playlistSongs.value = favoriteSongs.value
        _activeSubScreen.value = SubScreen.PLAYLIST_DETAIL
    }

    fun openMood(mood: String) {
        val moodCover = when (mood.lowercase()) {
            "happy" -> "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=500&auto=format&fit=crop&q=80"
            "sad" -> "https://images.unsplash.com/photo-1518495973542-4542c06a5843?w=500&auto=format&fit=crop&q=80"
            "love" -> "https://images.unsplash.com/photo-1516589178581-6cd7833ae3b2?w=500&auto=format&fit=crop&q=80"
            else -> "https://images.unsplash.com/photo-1434030216411-0b793f4b4173?w=500&auto=format&fit=crop&q=80"
        }
        val initialTracks = allSongs.value.filter {
            it.mood.contains(mood, ignoreCase = true) || it.genre.contains(mood, ignoreCase = true)
        }
        val moodPlaylist = Playlist(
            id = -2L,
            name = "$mood Mix",
            description = "Verified tracks matching $mood vibes across Bollywood, Punjabi & Pop",
            trackCount = initialTracks.size,
            coverUri = moodCover
        )
        _selectedPlaylist.value = moodPlaylist
        _playlistSongs.value = initialTracks
        _activeSubScreen.value = SubScreen.PLAYLIST_DETAIL
        viewModelScope.launch {
            val enriched = repository.getOrFetchMoodSongs(mood)
            if (enriched.isNotEmpty()) {
                _playlistSongs.value = enriched
                _selectedPlaylist.value = moodPlaylist.copy(trackCount = enriched.size)
            }
        }
    }

    fun playSong(song: Song, customQueue: List<Song>? = null, sourceOverride: String? = null) {
        val sanitizedQueue = customQueue?.filter { item ->
            item.isLocal || (item.contentUri.isNotBlank() &&
                !item.contentUri.startsWith("sc_transcode://") &&
                !item.contentUri.contains("audio-ssl.itunes.apple.com") &&
                !item.contentUri.contains("preview.saavncdn.com"))
        }?.ifEmpty { null }

        // Lazily upgrade iTunes/Apple bridge, SoundCloud transcoding tokens, or unresolved online tracks on tap
        if (song.id.startsWith("itunes_") ||
            song.id.startsWith("apple_") ||
            song.id.startsWith("sc_") ||
            song.contentUri.startsWith("sc_transcode://") ||
            song.contentUri.contains("audio-ssl.itunes.apple.com") ||
            song.contentUri.contains("preview.saavncdn.com") ||
            (!song.isLocal && song.contentUri.isBlank())
        ) {
            viewModelScope.launch {
                val upgraded = repository.resolvePlayableSong(song)
                if (!upgraded.isLocal && (!upgraded.isAvailable || upgraded.contentUri.isBlank())) {
                    _playbackStatusMessage.tryEmit("Full stream unavailable for \"${song.title}\" right now.")
                    return@launch
                }
                val finalQueue = sanitizedQueue?.let { listOf(upgraded) + it.filterNot { q -> q.id == upgraded.id } }
                playSongResolved(upgraded, finalQueue, sourceOverride)
            }
            return
        }
        playSongResolved(song, sanitizedQueue, sourceOverride)
    }

    private fun playSongResolved(song: Song, customQueue: List<Song>? = null, sourceOverride: String? = null) {
        val isFromSearch = _onlineSearchResults.value.any { it.id == song.id }
        playerManager.currentPlaybackSource = sourceOverride ?: if (isFromSearch) "SEARCH" else "DIRECT"

        val upcomingManual = playerManager.getUpcomingManualSongs()

        if (customQueue != null && customQueue.isNotEmpty() && !isSingleCatalogDump(customQueue)) {
            // Explicit Playlist / Album / Mood Mix / Daily Mix playback: preserve user/playlist order
            playerManager.markSongsAsManual(customQueue.map { it.id })
            playerManager.playSong(song, customQueue)
            return
        }

        if (isFromSearch || sourceOverride == "SEARCH") {
            // Fresh direct selection from Search: clear stale playlist manual queue so selected song always plays first cleanly
            playerManager.clearManualQueue()
        }

        // Start playback immediately with the selected song + upcoming manual tracks (0ms click latency)
        val poolSnapshot = (allSongs.value + _onlineSearchResults.value).distinctBy { it.id }
        val sessionHist = playerManager.getSessionHistory()
        val isPersonalized = personalizationEnabled.value
        val activeProfile = if (isPersonalized) _userTasteProfile.value else null

        val freshManual = if (isFromSearch || sourceOverride == "SEARCH") emptyList() else upcomingManual
        val immediateQueue = (listOf(song) + freshManual).distinctBy { it.id }
        playerManager.playSong(song, immediateQueue)

        // Compute hybrid initial recommendations off the Main thread, then enrich online
        contextUpdateJob?.cancel()
        contextUpdateJob = viewModelScope.launch {
            try {
                val fastRecommended = withContext(Dispatchers.Default) {
                    SmartRecommendationEngine.getRankedRecommendations(
                        baseSong = song,
                        pool = poolSnapshot,
                        filter = RecommendationFilter.ALL,
                        limit = 8,
                        userProfile = activeProfile,
                        sessionHistory = sessionHist,
                        upcomingQueueIds = upcomingManual.map { it.id }.toSet(),
                        personalizationEnabled = isPersonalized
                    )
                }
                if (fastRecommended.isNotEmpty() && playerManager.currentSong.value?.id == song.id) {
                    playerManager.updateAutoRecommendedTail(song.id, fastRecommended)
                }

                val freshBatch = AutoplayService.generateNextAutoplayBatch(
                    lastSong = song,
                    localCatalog = allSongs.value,
                    musicDao = repository.getMusicDao(),
                    sessionHistory = playerManager.getSessionHistory(),
                    upcomingQueueIds = upcomingManual.map { it.id }.toSet(),
                    preferredMoods = userMoods.value,
                    preferredLanguages = preferredLanguages.value,
                    personalizationEnabled = personalizationEnabled.value,
                    explorationRatePct = explorationRatePct.value,
                    limit = 10,
                    onInsertOnlineSongs = { online ->
                        repository.insertSongs(online)
                    }
                )
                if (freshBatch.isNotEmpty()) {
                    playerManager.updateAutoRecommendedTail(song.id, freshBatch)
                    // Log impressions for recommendation quality monitoring
                    freshBatch.take(5).forEach { rec ->
                        repository.logRecommendationFeedback(
                            seedSongId = song.id,
                            recommendedSongId = rec.id,
                            action = "SHOWN"
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w("MainViewModel", "Async recommendation context update fallback: ${e.message}")
            }
        }
    }

    private fun isSingleCatalogDump(queue: List<Song>): Boolean {
        val currentAll = allSongs.value
        return currentAll.size > 6 && queue.size == currentAll.size && queue.firstOrNull()?.id == currentAll.firstOrNull()?.id
    }

    fun toggleDsp(): Boolean {
        val current = _equalizerState.value
        val newState = !current.isEnabled
        val isZeroedFlat = current.bandLevels.all { it == 0 } &&
            current.bassBoost == 0 &&
            current.virtualizer == 0
        val updated = if (newState && isZeroedFlat) {
            val master = EqualizerPresets.PRESETS["8K Ultra Studio Master"]
            if (master != null) {
                current.copy(
                    isEnabled = true,
                    presetName = master.name,
                    bandLevels = master.bandLevels,
                    bassBoost = master.bassBoost,
                    virtualizer = master.virtualizer,
                    isAutoGenreEnabled = false
                )
            } else {
                current.copy(isEnabled = true, isAutoGenreEnabled = false)
            }
        } else {
            current.copy(isEnabled = newState, isAutoGenreEnabled = false)
        }
        updateEqualizer(updated)
        return newState
    }

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    private val _discoveredUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val discoveredUpdate: StateFlow<AppUpdateInfo?> = _discoveredUpdate.asStateFlow()

    private val _isDownloadingUpdate = MutableStateFlow(false)
    val isDownloadingUpdate: StateFlow<Boolean> = _isDownloadingUpdate.asStateFlow()

    private val _updateDownloadProgress = MutableStateFlow(0f)
    val updateDownloadProgress: StateFlow<Float> = _updateDownloadProgress.asStateFlow()

    @Volatile
    private var lastUpdateCheckMs = 0L

    fun dismissUpdateDialog() {
        _availableUpdate.value = null
    }

    fun reopenUpdateDialog() {
        _discoveredUpdate.value?.let { _availableUpdate.value = it }
    }

    fun checkForAppUpdatesIfStale() {
        val now = System.currentTimeMillis()
        if (now - lastUpdateCheckMs < 120_000L) return
        checkForAppUpdates(isManual = false, context = null)
    }

    fun startUpdate(context: Context) {
        val info = _availableUpdate.value ?: _discoveredUpdate.value ?: return
        _availableUpdate.value = info
        viewModelScope.launch {
            _isDownloadingUpdate.value = true
            _updateDownloadProgress.value = 0f
            val apkFile = AppUpdateManager.downloadApk(context, info.apkDownloadUrl) { progress ->
                _updateDownloadProgress.value = progress
            }
            _isDownloadingUpdate.value = false
            if (apkFile != null && apkFile.exists()) {
                AppUpdateManager.installApk(context, apkFile)
                _availableUpdate.value = null
            }
        }
    }

    fun checkForAppUpdates(isManual: Boolean = false, context: Context? = null) {
        lastUpdateCheckMs = System.currentTimeMillis()
        if (isManual && context != null) {
            try {
                android.widget.Toast.makeText(context, "Checking for latest Swarix update...", android.widget.Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {}
        }
        viewModelScope.launch {
            try {
                val info = AppUpdateManager.checkForUpdate(BuildConfig.VERSION_NAME)
                if (info != null && info.hasUpdate) {
                    val prevVer = _discoveredUpdate.value?.latestVersion
                    _discoveredUpdate.value = info
                    if (isManual || prevVer != info.latestVersion) {
                        _availableUpdate.value = info
                    }
                } else if (isManual && context != null) {
                    withContext(Dispatchers.Main) {
                        try {
                            if (info != null && !info.hasUpdate) {
                                android.widget.Toast.makeText(
                                    context,
                                    "Swarix is up to date (v${BuildConfig.VERSION_NAME})",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                android.widget.Toast.makeText(
                                    context,
                                    "Opening direct downloads page...",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                                val browserIntent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://github.com/RitikkumarAI/swarix/releases/latest")
                                ).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(browserIntent)
                            }
                        } catch (_: Exception) {}
                    }
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Check updates error", e)
                if (isManual && context != null) {
                    withContext(Dispatchers.Main) {
                        try {
                            val browserIntent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/RitikkumarAI/swarix/releases/latest")
                            ).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(browserIntent)
                        } catch (_: Exception) {}
                    }
                }
            }
        }
    }

    fun togglePlayPause() = playerManager.togglePlayPause()
    fun playNext() = playerManager.playNext()
    fun playPrevious() = playerManager.playPrevious()
    fun seekTo(positionMs: Long) = playerManager.seekTo(positionMs)
    val isKaraokeModeActive: StateFlow<Boolean> = playerManager.isKaraokeModeActive
    fun setKaraokeMode(enabled: Boolean) {
        playerManager.setKaraokeMode(enabled)
        if (!enabled) {
            val eq = _equalizerState.value
            // Restore the user's persisted EQ bands rather than resetting to flat zero
            playerManager.applyEqualizerState(eq.isEnabled, eq.bandLevels, eq.bassBoost, eq.virtualizer)
        }
    }
    val isAudioNormalizationEnabled: StateFlow<Boolean> = playerManager.isAudioNormalizationEnabled
    fun setAudioNormalizationEnabled(enabled: Boolean) {
        playerManager.setAudioNormalizationEnabled(enabled)
        viewModelScope.launch {
            preferences.setAudioNormalizationEnabled(enabled)
        }
    }
    val playbackHealthStatus: StateFlow<String> = playerManager.playbackHealthManager.healthStatus
    val playbackRecoveryCount: StateFlow<Int> = playerManager.playbackHealthManager.recoveryCount
    fun resetPlayer() = playerManager.resetPlayer()
    fun getDiagnosticLogs() = playerManager.diagnosticLogger.getLogHistory()
    fun dumpDiagnosticLogs() = playerManager.dumpDiagnosticLogs()
    fun toggleShuffle() = playerManager.toggleShuffle()
    fun cycleRepeatMode() = playerManager.cycleRepeatMode()
    fun removeFromQueue(index: Int) = playerManager.removeFromQueue(index)
    fun addToQueue(song: Song) = playerManager.addToQueue(song)
    fun playNextInQueue(song: Song) = playerManager.playNextInQueue(song)
    fun clearQueue() = playerManager.clearQueue()
    fun setSleepTimer(minutes: Int, fadeSeconds: Int = 60, isEndOfTrack: Boolean = false) =
        playerManager.setSleepTimer(minutes, fadeSeconds, isEndOfTrack)
    fun addSleepTimerMinutes(minutesToAdd: Int) = playerManager.addSleepTimerMinutes(minutesToAdd)
    fun cancelSleepTimer() = playerManager.cancelSleepTimer()

    fun toggleFavorite(song: Song) {
        val newFav = !song.isFavorite
        playerManager.updateCurrentSongFavorite(newFav)
        com.example.core.recommendation.SpotifyBaRTBanditService.recordExplicitSignal(song, positive = newFav, magnitude = 2.5)
        viewModelScope.launch {
            repository.toggleFavorite(song)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
        }
    }

    fun createPlaylist(name: String, description: String) {
        viewModelScope.launch {
            repository.createPlaylist(name, description)
        }
    }

    fun createPlaylistWithSongs(
        name: String,
        description: String,
        songs: List<Song>,
        isSmart: Boolean = true,
        onComplete: ((Long) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val id = repository.createPlaylistWithSongs(name, description, songs, isSmart)
            onComplete?.invoke(id)
        }
    }

    fun setAiBlendMode(mode: AiBlendMode) {
        _selectedAiBlendMode.value = mode
    }

    fun setAiDjMode(mode: AiDjMode) {
        viewModelScope.launch {
            preferences.setAiDjMode(mode)
            aiDjManager.setMode(mode)
        }
    }

    fun cycleAiDjMode() {
        val next = when (aiDjMode.value) {
            AiDjMode.OFF -> AiDjMode.LOW
            AiDjMode.LOW -> AiDjMode.FULL
            AiDjMode.FULL -> AiDjMode.OFF
        }
        setAiDjMode(next)
    }

    fun removeSongFromAiMessage(messageId: String, songId: String) {
        _aiChatMessages.value = _aiChatMessages.value.map { msg ->
            if (msg.id == messageId) {
                val updated = msg.curatedTracks.filterNot { it.song.id == songId }
                if (updated.isNotEmpty() && msg.suggestedPlaylistTitle == lastAiPlaylistTitle) {
                    lastAiPlaylistSongs = updated.map { it.song }
                }
                msg.copy(curatedTracks = updated)
            } else {
                msg
            }
        }
    }

    fun submitAiPrompt(
        prompt: String,
        explicitMode: AiBlendMode = _selectedAiBlendMode.value
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) return

        _aiChatMessages.value = _aiChatMessages.value + AiChatMessageState(
            senderIsUser = true,
            text = cleanPrompt
        )
        _isAiProcessing.value = true

        viewModelScope.launch {
            try {
                val offlineOnly = offlineModeEnabled.value
                val localSnapshot = allSongs.value
                val current = currentSong.value
                val recent = recentlyPlayed.value
                val favs = favoriteSongs.value
                val profile = _userTasteProfile.value

                val response = SwarixAiOrchestrator.processTurn(
                    prompt = cleanPrompt,
                    explicitBlendMode = explicitMode,
                    localCatalog = localSnapshot,
                    currentSong = current,
                    recentlyPlayed = recent,
                    favoriteSongs = favs,
                    userProfile = profile,
                    previousPlaylist = lastAiPlaylistSongs,
                    previousTitle = lastAiPlaylistTitle,
                    onlineSearch = if (offlineOnly) null else { q -> repository.searchOnlineDetailed(q).songs },
                    lyricsSearch = if (offlineOnly) null else { q -> repository.searchLyricsOnline(q, maxSongs = 6) },
                    artistCatalogFetcher = if (offlineOnly) null else { artist -> repository.fetchArtistCompleteCatalog(artist, maxSongs = 45).songs },
                    aiCommentaryGenerator = if (offlineOnly) null else { llmPrompt ->
                        try {
                            withTimeout(4_500L) {
                                Firebase.ai.generativeModel("gemini-2.0-flash").generateContent(llmPrompt).text
                            }
                        } catch (_: Throwable) {
                            null
                        }
                    }
                )

                val curatedSongs = response.curatedTracks.map { it.song }
                if (curatedSongs.isNotEmpty()) {
                    lastAiPlaylistTitle = response.playlistTitle
                    lastAiPlaylistSongs = curatedSongs
                    val newToDb = curatedSongs.filter { s -> localSnapshot.none { it.id == s.id } }
                    if (newToDb.isNotEmpty()) {
                        repository.insertSongs(newToDb)
                    }
                }

                when (val act = response.copilotAction) {
                    is AiCopilotAction.PlaySongs -> if (act.songs.isNotEmpty()) playSong(act.songs.first(), act.songs, sourceOverride = "AI_COPILOT")
                    is AiCopilotAction.PlayNextInQueue -> act.songs.asReversed().forEach { playNextInQueue(it) }
                    is AiCopilotAction.AddToQueue -> act.songs.forEach { addToQueue(it) }
                    is AiCopilotAction.ApplyEqualizer -> {
                        EqualizerPresets.resolvePreset(act.presetName)?.let { preset ->
                            updateEqualizer(
                                equalizerState.value.copy(
                                    isEnabled = true,
                                    presetName = preset.name,
                                    bandLevels = preset.bandLevels,
                                    bassBoost = preset.bassBoost,
                                    virtualizer = preset.virtualizer,
                                    isAutoGenreEnabled = false
                                )
                            )
                        }
                    }
                    is AiCopilotAction.SetSleepTimer -> setSleepTimer(act.minutes, 60, false)
                    is AiCopilotAction.SavePlaylist -> createPlaylistWithSongs(act.title, "Created by Swarix AI Copilot", act.songs)
                    is AiCopilotAction.SkipNextAndQueueSimilar -> {
                        if (act.queueSongs.isNotEmpty()) {
                            playSong(act.queueSongs.first(), act.queueSongs, sourceOverride = "AI_COPILOT")
                        } else {
                            playNext()
                        }
                    }
                    is AiCopilotAction.SetAiDjMode -> {
                        setAiDjMode(act.mode)
                        if (act.startTracks.isNotEmpty()) {
                            playSong(act.startTracks.first(), act.startTracks, sourceOverride = "AI_DJ")
                        }
                    }
                    null -> Unit
                }

                _aiChatMessages.value = _aiChatMessages.value + AiChatMessageState(
                    senderIsUser = false,
                    text = response.replyText,
                    curatedTracks = response.curatedTracks,
                    suggestedPlaylistTitle = response.playlistTitle,
                    actionLabel = response.actionLabel,
                    isLoreAnswer = response.isLoreAnswer
                )
            } catch (e: Exception) {
                Log.w("MainViewModel", "Swarix AI prompt processing failed: ${e.message}")
                _aiChatMessages.value = _aiChatMessages.value + AiChatMessageState(
                    senderIsUser = false,
                    text = "माफ़ कीजिए, अभी प्रॉम्प्ट प्रोसेस करने में दिक्कत आई। कृपया किसी सिंगर या मूड के नाम से फिर कोशिश करें।"
                )
            } finally {
                _isAiProcessing.value = false
            }
        }
    }

    fun updateEqualizer(newState: EqualizerState) {
        _equalizerState.value = newState
        playerManager.applyEqualizerState(
            enabled = newState.isEnabled,
            bandLevels = newState.bandLevels,
            bassBoost = newState.bassBoost,
            virtualizer = newState.virtualizer
        )

        viewModelScope.launch {
            preferences.saveEqualizerState(newState)
        }
    }

    fun selectSoundstageMode(mode: String) {
        viewModelScope.launch {
            preferences.setSoundstageMode(mode)
        }
        val flatPreset = EqualizerPresets.PRESETS["Flat"]
        val resetToCleanFlat = { enabled: Boolean ->
            updateEqualizer(
                _equalizerState.value.copy(
                    isEnabled = enabled,
                    presetName = flatPreset?.name ?: "Flat",
                    bandLevels = flatPreset?.bandLevels ?: List(10) { 0 },
                    bassBoost = 0,
                    virtualizer = 0,
                    isAutoGenreEnabled = false
                )
            )
        }
        when {
            mode.contains("128", ignoreCase = true) -> {
                setAudioQuality("Standard (128 kbps)")
                resetToCleanFlat(false)
            }
            mode.contains("320", ignoreCase = true) -> {
                setAudioQuality("4K Premium Master (320 kbps)")
                resetToCleanFlat(false)
            }
            mode.contains("24-bit", ignoreCase = true) || mode.contains("Lossless", ignoreCase = true) -> {
                setAudioQuality("8K Ultra Studio Master (Lossless Hi-Res)")
                resetToCleanFlat(false)
            }
            mode.contains("Dolby Atmos", ignoreCase = true) -> {
                EqualizerPresets.PRESETS["Dolby Atmos Spatial"]?.let { preset ->
                    updateEqualizer(
                        _equalizerState.value.copy(
                            isEnabled = true,
                            presetName = preset.name,
                            bandLevels = preset.bandLevels,
                            bassBoost = preset.bassBoost,
                            virtualizer = preset.virtualizer,
                            isAutoGenreEnabled = false
                        )
                    )
                }
            }
            mode.contains("Concert", ignoreCase = true) -> {
                EqualizerPresets.PRESETS["Concert Hall Live"]?.let { preset ->
                    updateEqualizer(
                        _equalizerState.value.copy(
                            isEnabled = true,
                            presetName = preset.name,
                            bandLevels = preset.bandLevels,
                            bassBoost = preset.bassBoost,
                            virtualizer = preset.virtualizer,
                            isAutoGenreEnabled = false
                        )
                    )
                }
            }
            mode.contains("8K Ultra Studio", ignoreCase = true) -> {
                EqualizerPresets.PRESETS["8K Ultra Studio Master"]?.let { preset ->
                    updateEqualizer(
                        _equalizerState.value.copy(
                            isEnabled = true,
                            presetName = preset.name,
                            bandLevels = preset.bandLevels,
                            bassBoost = preset.bassBoost,
                            virtualizer = preset.virtualizer,
                            isAutoGenreEnabled = false
                        )
                    )
                }
            }
            mode.contains("Bypass", ignoreCase = true) -> {
                resetToCleanFlat(false)
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferences.setThemeMode(mode)
        }
    }

    fun setAudioQuality(quality: String) {
        playerManager.setPreferredAudioQuality(quality, reloadActiveStream = true)
        viewModelScope.launch {
            preferences.setAudioQuality(quality)
        }
    }

    fun setLanguage(language: String) {
        viewModelScope.launch {
            preferences.setLanguage(language)
        }
    }

    fun setRegion(region: String) {
        viewModelScope.launch {
            preferences.setRegion(region)
        }
    }

    fun setBatterySaverEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setBatterySaverEnabled(enabled)
            batteryMonitor.setManualBatterySaver(enabled)
        }
    }

    fun setOfflineModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setOfflineModeEnabled(enabled)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    fun finishOnboarding(moods: Set<String>) {
        viewModelScope.launch {
            preferences.setUserMoods(moods)
            preferences.setOnboardingDone(true)
        }
    }

    fun rescanLibrary() {
        viewModelScope.launch {
            repository.scanLocalDeviceAudio()
            com.example.workers.MetadataEnrichmentWorker.enqueueImmediate(getApplication())
        }
    }

    fun runAiMetadataEnrichment() {
        com.example.workers.MetadataEnrichmentWorker.enqueueImmediate(getApplication())
    }

    fun setCrossfadeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setCrossfadeEnabled(enabled)
            playerManager.setCrossfade(enabled, crossfadeSeconds.value)
        }
    }

    fun setCrossfadeSeconds(seconds: Int) {
        viewModelScope.launch {
            preferences.setCrossfadeSeconds(seconds)
            playerManager.setCrossfade(crossfadeEnabled.value, seconds)
        }
    }

    fun setAppleAutomixEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAppleAutomixEnabled(enabled)
            playerManager.setAppleAutomix(enabled, appleAutomixSeconds.value)
        }
    }

    fun setAppleAutomixSeconds(seconds: Int) {
        viewModelScope.launch {
            val safe = seconds.coerceIn(4, 15)
            preferences.setAppleAutomixSeconds(safe)
            playerManager.setAppleAutomix(appleAutomixEnabled.value, safe)
        }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setGaplessPlayback(enabled)
            playerManager.setGaplessPlayback(enabled)
        }
    }

    fun previewCrossfade(durationSeconds: Int) {
        playerManager.previewCrossfade(durationSeconds)
    }

    fun playDailyMix(mix: DailyMix) {
        if (mix.songs.isNotEmpty()) {
            playSong(mix.songs.first(), mix.songs)
        }
    }

    fun openDailyMix(mix: DailyMix) {
        _selectedPlaylist.value = mix.toPlaylist()
        _playlistSongs.value = mix.songs
        _activeSubScreen.value = SubScreen.PLAYLIST_DETAIL
    }

    fun regenerateDailyMixes() {
        _dailyMixes.value = SmartPlaylistGenerator.generateDailyMixes(
            allSongs = allSongs.value.shuffled(),
            recentlyPlayed = recentlyPlayed.value,
            favoriteSongs = favoriteSongs.value,
            preferredMoods = userMoods.value,
            userProfile = _userTasteProfile.value
        )
    }

    fun saveSmartPlaylist(mix: DailyMix) {
        viewModelScope.launch {
            val playlistId = repository.createPlaylist(mix.title, mix.reason, mix.coverUri)
            mix.songs.forEach { song ->
                repository.addSongToPlaylist(playlistId, song.id)
            }
        }
    }

    fun cacheSong(song: Song) {
        cacheManager.cacheSong(song)
    }

    fun removeCachedSong(songId: String) {
        cacheManager.removeCachedSong(songId)
    }

    fun clearOfflineCache() {
        cacheManager.clearEntireCache()
    }

    fun formatCacheBytes(bytes: Long): String {
        return LocalStorageCacheManager.formatBytes(bytes)
    }

    // ---------------------------------------------------------------------------------------------
    // Tactile Bass Haptics Controller
    // ---------------------------------------------------------------------------------------------
    val bassHapticsEnabled: StateFlow<Boolean> = playerManager.bassHapticEngine.isEnabled
    val bassHapticsIntensity: StateFlow<HapticIntensity> = playerManager.bassHapticEngine.intensity

    fun setBassHapticsEnabled(enabled: Boolean) {
        playerManager.bassHapticEngine.setEnabled(enabled)
    }

    fun setBassHapticsIntensity(intensity: HapticIntensity) {
        playerManager.bassHapticEngine.setIntensity(intensity)
    }

    // ---------------------------------------------------------------------------------------------
    // AI Smart Shuffle Powered by Gemini
    // ---------------------------------------------------------------------------------------------
    private val _isSmartShuffling = MutableStateFlow(false)
    val isSmartShuffling: StateFlow<Boolean> = _isSmartShuffling.asStateFlow()

    private val _smartShuffleMessage = MutableStateFlow<String?>(null)
    val smartShuffleMessage: StateFlow<String?> = _smartShuffleMessage.asStateFlow()

    fun clearSmartShuffleMessage() {
        _smartShuffleMessage.value = null
    }

    fun smartShuffleQueue(onResult: ((Boolean, String) -> Unit)? = null) {
        val currentQueue = playerManager.queue.value
        if (currentQueue.size < 2) {
            val msg = "Queue needs at least 2 songs for Smart Shuffle"
            _smartShuffleMessage.value = msg
            onResult?.invoke(false, msg)
            return
        }

        viewModelScope.launch {
            _isSmartShuffling.value = true
            try {
                val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                val timeOfDay = when (hour) {
                    in 5..11 -> "Morning Energize"
                    in 12..16 -> "Afternoon Focus"
                    in 17..21 -> "Evening Groove"
                    else -> "Late-Night Chill"
                }

                val recent = recentlyPlayed.value.take(6)
                val favs = favoriteSongs.value.take(6)
                val topArtists = (recent + favs).map { it.artist }.distinct().take(4)
                val topGenres = (recent + favs).map { it.genre }.filter { it.isNotBlank() }.distinct().take(4)

                val queueSummary = currentQueue.map { s ->
                    "{id: '${s.id}', title: '${s.title}', artist: '${s.artist}', genre: '${s.genre}', mood: '${s.mood}'}"
                }.joinToString(",\n")

                val model = Firebase.ai.generativeModel("gemini-2.0-flash")
                val prompt = """
                    You are an intelligent music queue curator and dynamic smart DJ.
                    Reorder the following music playback queue based on the current time of day ($timeOfDay, hour $hour:00) and user habits (favorite artists: ${topArtists.joinToString()}, preferred genres: ${topGenres.joinToString()}).
                    Current queue:
                    [$queueSummary]

                    Reorder the tracks to create an ultra-smooth acoustic transition and personalized vibe flow for $timeOfDay.
                    Return ONLY a JSON array of the song IDs in the newly ordered sequence:
                    ["id1", "id2", "id3", ...]
                """.trimIndent()

                val response = withTimeout(15_000L) {
                    model.generateContent(prompt)
                }

                val text = response.text ?: ""
                val start = text.indexOf('[')
                val end = text.lastIndexOf(']')

                if (start != -1 && end != -1 && end > start) {
                    val jsonArray = JSONArray(text.substring(start, end + 1))
                    val newOrderIds = mutableListOf<String>()
                    for (i in 0 until jsonArray.length()) {
                        newOrderIds.add(jsonArray.getString(i))
                    }

                    val reorderedList = mutableListOf<Song>()
                    val queueMap = currentQueue.associateBy { it.id }

                    for (id in newOrderIds) {
                        queueMap[id]?.let {
                            if (!reorderedList.contains(it)) {
                                reorderedList.add(it)
                            }
                        }
                    }

                    for (song in currentQueue) {
                        if (!reorderedList.contains(song)) {
                            reorderedList.add(song)
                        }
                    }

                    if (reorderedList.isNotEmpty()) {
                        playerManager.replaceQueue(reorderedList)
                        // Cache in DataStore for offline Smart Shuffle access
                        aiCacheDataStore.cacheSmartShuffleOrder(timeOfDay, reorderedList.map { it.id })
                        aiCacheDataStore.cacheMultipleSongsMoods(reorderedList.associate { it.id to listOf(it.mood) })

                        val msg = "Smart Shuffle: Queue personalized for $timeOfDay!"
                        _smartShuffleMessage.value = msg
                        onResult?.invoke(true, msg)
                    } else {
                        throw Exception("Empty reordered list")
                    }
                } else {
                    throw Exception("No valid JSON array found")
                }
            } catch (e: Exception) {
                val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                val fallbackTime = if (hour in 6..17) "Daytime" else "Night"
                val reordered = smartFallbackQueueOrder(currentQueue, hour)
                playerManager.replaceQueue(reordered)
                val msg = "Smart Shuffle (Offline DataStore cache): $fallbackTime flow applied!"
                _smartShuffleMessage.value = msg
                onResult?.invoke(true, msg)
            } finally {
                _isSmartShuffling.value = false
            }
        }
    }

    private fun smartFallbackQueueOrder(queue: List<Song>, hour: Int): List<Song> {
        val current = playerManager.currentSong.value
        val others = queue.filter { it.id != current?.id }

        val timeSlot = if (hour in 6..11) "morning" else if (hour in 12..17) "afternoon" else if (hour in 18..22) "evening" else "night"
        val cachedSlotIds = aiCacheDataStore.getCachedSmartShuffleForTime(timeSlot)

        val sortedOthers = if (cachedSlotIds.isNotEmpty()) {
            val map = others.associateBy { it.id }
            val fromCache = cachedSlotIds.mapNotNull { map[it] }
            val missing = others.filter { !fromCache.contains(it) }
            fromCache + missing
        } else if (hour in 22..24 || hour in 0..6) {
            others.sortedByDescending {
                val cachedMoods = aiCacheDataStore.getCachedMoodsForSong(it.id)
                it.mood.contains("Chill", true) || it.genre.contains("Acoustic", true) || cachedMoods.any { m -> m.contains("Chill", true) }
            }
        } else if (hour in 7..11) {
            others.sortedByDescending {
                val cachedMoods = aiCacheDataStore.getCachedMoodsForSong(it.id)
                it.genre.contains("Pop", true) || it.mood.contains("Energy", true) || cachedMoods.any { m -> m.contains("Energy", true) }
            }
        } else {
            others.shuffled()
        }
        return if (current != null) listOf(current) + sortedOthers else sortedOthers
    }

    data class VoiceCommandHistoryItem(
        val id: String = java.util.UUID.randomUUID().toString(),
        val spokenText: String,
        val resultMessage: String,
        val timestamp: Long = System.currentTimeMillis(),
        val resultType: String,
        val param: String
    )

    private val _voiceCommandHistory = MutableStateFlow<List<VoiceCommandHistoryItem>>(emptyList())
    val voiceCommandHistory: StateFlow<List<VoiceCommandHistoryItem>> = _voiceCommandHistory.asStateFlow()

    fun recordVoiceCommand(spokenText: String, result: com.example.speech.VoiceCommandResult) {
        val (type, param, msg) = when (result) {
            is com.example.speech.VoiceCommandResult.MoodRadio -> Triple("MoodRadio", result.mood, result.message)
            is com.example.speech.VoiceCommandResult.Equalizer -> Triple("Equalizer", result.updatedState.presetName, result.message)
            is com.example.speech.VoiceCommandResult.PlaybackAction -> Triple("Playback", result.action, result.message)
            is com.example.speech.VoiceCommandResult.AiCopilotQuery -> Triple("AiCopilot", result.queryText, result.message)
            is com.example.speech.VoiceCommandResult.Unrecognized -> Triple("Unrecognized", result.spokenText, result.suggestion)
        }
        val item = VoiceCommandHistoryItem(spokenText = spokenText, resultMessage = msg, resultType = type, param = param)
        _voiceCommandHistory.value = listOf(item) + _voiceCommandHistory.value.take(19)
    }

    fun retriggerVoiceCommand(
        item: VoiceCommandHistoryItem,
        onOpenMoodRadio: (String) -> Unit = {},
        onOpenEqualizer: () -> Unit = {}
    ) {
        when (item.resultType) {
            "Equalizer" -> {
                val preset = EqualizerPresets.resolvePreset(item.param) ?: EqualizerPresets.PRESETS["Bass Heavy"]
                if (preset != null) {
                    val updated = equalizerState.value.copy(
                        isEnabled = true,
                        presetName = preset.name,
                        bandLevels = preset.bandLevels,
                        bassBoost = preset.bassBoost,
                        virtualizer = preset.virtualizer
                    )
                    updateEqualizer(updated)
                    onOpenEqualizer()
                }
            }
            "MoodRadio" -> {
                onOpenMoodRadio(item.param)
            }
            "AiCopilot" -> {
                submitAiPrompt(item.param)
            }
            "Playback" -> {
                when (item.param.lowercase()) {
                    "resume", "play" -> if (!isPlaying.value) togglePlayPause()
                    "pause", "stop" -> if (isPlaying.value) togglePlayPause()
                    "next" -> playNext()
                    "previous" -> playPrevious()
                    "smart_shuffle" -> smartShuffleQueue()
                }
            }
        }
    }

    fun clearVoiceCommandHistory() {
        _voiceCommandHistory.value = emptyList()
    }

    fun executeVoiceCommand(
        result: com.example.speech.VoiceCommandResult,
        onOpenMoodRadio: (String) -> Unit = {},
        onOpenEqualizer: () -> Unit = {}
    ) {
        when (result) {
            is com.example.speech.VoiceCommandResult.MoodRadio -> {
                onOpenMoodRadio(result.mood)
            }
            is com.example.speech.VoiceCommandResult.Equalizer -> {
                updateEqualizer(result.updatedState)
                onOpenEqualizer()
            }
            is com.example.speech.VoiceCommandResult.PlaybackAction -> {
                when (result.action.lowercase()) {
                    "resume", "play" -> if (!isPlaying.value) togglePlayPause()
                    "pause", "stop" -> if (isPlaying.value) togglePlayPause()
                    "next" -> playNext()
                    "previous" -> playPrevious()
                    "smart_shuffle" -> smartShuffleQueue()
                }
            }
            is com.example.speech.VoiceCommandResult.AiCopilotQuery -> {
                submitAiPrompt(result.queryText)
            }
            is com.example.speech.VoiceCommandResult.Unrecognized -> {}
        }
    }

    fun setSmartAutoplayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSmartAutoplayEnabled(enabled)
            playerManager.setSmartAutoplayEnabled(enabled)
        }
    }

    fun saveCustomPreset(name: String, bandLevels: List<Int>, bassBoost: Int, virtualizer: Int) {
        viewModelScope.launch {
            val currentMap = customPresets.value.toMutableMap()
            currentMap[name] = com.example.core.equalizer.EqualizerPresets.PresetDefinition(
                name = name,
                bandLevels = bandLevels,
                bassBoost = bassBoost,
                virtualizer = virtualizer,
                recommendedGenres = listOf("Custom"),
                description = "Custom tuned preset: $name",
                iconEmoji = "🎚️"
            )
            preferences.setCustomPresetsJson(serializeCustomPresets(currentMap))
        }
    }

    fun deleteCustomPreset(name: String) {
        viewModelScope.launch {
            val currentMap = customPresets.value.toMutableMap()
            currentMap.remove(name)
            preferences.setCustomPresetsJson(serializeCustomPresets(currentMap))
        }
    }

    private fun deserializeCustomPresets(json: String): Map<String, com.example.core.equalizer.EqualizerPresets.PresetDefinition> {
        val map = mutableMapOf<String, com.example.core.equalizer.EqualizerPresets.PresetDefinition>()
        try {
            if (json.isNotBlank() && json != "{}") {
                val root = JSONObject(json)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val obj = root.getJSONObject(key)
                    val bandsArray = obj.getJSONArray("bandLevels")
                    val bands = mutableListOf<Int>()
                    for (i in 0 until bandsArray.length()) {
                        bands.add(bandsArray.getInt(i))
                    }
                    map[key] = com.example.core.equalizer.EqualizerPresets.PresetDefinition(
                        name = obj.getString("name"),
                        bandLevels = bands,
                        bassBoost = obj.optInt("bassBoost", 50),
                        virtualizer = obj.optInt("virtualizer", 30),
                        recommendedGenres = listOf("Custom"),
                        description = obj.optString("description", "Custom user preset"),
                        iconEmoji = obj.optString("iconEmoji", "🎚️")
                    )
                }
            }
        } catch (e: Exception) {
            Log.w("MainViewModel", "Error deserializing custom presets: ${e.message}")
        }
        return map
    }

    private fun serializeCustomPresets(map: Map<String, com.example.core.equalizer.EqualizerPresets.PresetDefinition>): String {
        val root = JSONObject()
        map.forEach { (key, preset) ->
            val obj = JSONObject().apply {
                put("name", preset.name)
                val bandsArray = JSONArray()
                preset.bandLevels.forEach { bandsArray.put(it) }
                put("bandLevels", bandsArray)
                put("bassBoost", preset.bassBoost)
                put("virtualizer", preset.virtualizer)
                put("description", preset.description)
                put("iconEmoji", preset.iconEmoji)
            }
            root.put(key, obj)
        }
        return root.toString()
    }

    fun reorderQueue(fromIndex: Int, toIndex: Int) {
        playerManager.reorderQueue(fromIndex, toIndex)
    }

    fun downloadSongsBatch(songs: List<Song>) {
        if (songs.isEmpty()) return
        viewModelScope.launch {
            _isBatchDownloading.value = true
            cacheManager.cacheSongsBatch(songs) { current, total ->
                _batchDownloadProgress.value = current to total
                if (current >= total) {
                    _isBatchDownloading.value = false
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        aiDjManager.release()
        voiceCommandManager.release()
        batteryMonitor.release()
    }
}
