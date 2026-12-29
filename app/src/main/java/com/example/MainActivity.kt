package com.example

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ui.components.PerformanceTracker
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.dp
import com.example.ui.components.VoiceCommandSheet
import com.example.ui.viewmodels.MoodRadioViewModel
import com.example.ui.MainViewModel
import com.example.ui.SubScreen
import com.example.ui.components.MiniPlayer
import com.example.ui.components.NavItem
import com.example.ui.components.SwarixBottomNavigation
import com.example.ui.screens.ai.SwarixAiScreen
import com.example.ui.screens.downloads.DownloadsScreen
import com.example.ui.screens.equalizer.EqualizerScreen
import com.example.ui.screens.home.HomeScreen
import com.example.ui.screens.library.LibraryScreen
import com.example.ui.screens.lyrics.LyricsScreen
import com.example.ui.screens.onboarding.OnboardingScreen
import com.example.ui.screens.player.NowPlayingScreen
import com.example.ui.screens.artist.ArtistProfileScreen
import com.example.ui.screens.playlist.PlaylistDetailScreen
import com.example.ui.screens.queue.PlayQueueScreen
import com.example.ui.screens.search.SearchScreen
import com.example.ui.screens.settings.CrossfadeSettingsScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.splash.SplashScreen
import com.example.ui.screens.stats.ListeningStatsScreen
import com.example.ui.screens.ai.MoodRadioScreen
import com.example.ui.screens.sync.SyncSessionScreen
import com.example.ui.theme.LocalSwarixColors
import com.example.ui.theme.SwarixTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Configure App Check before any UI or Firebase operations
        configureAppCheck(this, intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PerformanceTracker.startTracking(this)
        }

        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
        // Note: MusicPlaybackService starts lazily on actual playback via PlayerManager.startPlaybackService()
        // so MainActivity startup never blocks the Main Looper or triggers FGS timing ANRs.
        
        // Request 120Hz refresh rate safely
        try {
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                window.windowManager?.defaultDisplay
            }
            val bestModeId = display?.supportedModes?.maxByOrNull { it.refreshRate }?.modeId
            if (bestModeId != null && bestModeId != 0) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestModeId
                }
            }
        } catch (e: Exception) {
            Log.w("MainActivity", "Could not set 120Hz display mode", e)
        }

        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()

            SwarixTheme(themeMode = themeMode) {
                SwarixApp(mainViewModel = mainViewModel)
            }
        }
    }
}

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .apply()
                Log.d(TAG, "App Check debug secret configured successfully.")
            }
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                }
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

@Composable
fun SwarixApp(mainViewModel: MainViewModel) {
    var showSplash by remember { mutableStateOf(true) }
    val onboardingDone by mainViewModel.onboardingDone.collectAsStateWithLifecycle()
    val colors = LocalSwarixColors.current

    // Phase 1: Splash / Loading Screen
    if (showSplash) {
        SplashScreen(
            onTimeout = { showSplash = false }
        )
        return
    }

    // Phase 2: Startup / Onboarding Flow
    if (!onboardingDone) {
        OnboardingScreen(
            onFinishOnboarding = { moods ->
                mainViewModel.finishOnboarding(moods)
            }
        )
        return
    }

    // Phase 3: Main Swarix Application Dashboard (collect ONLY shell-level flows here so per-tab/background updates don't recompose the whole tree)
    val currentTab by mainViewModel.currentTab.collectAsStateWithLifecycle()
    val activeSubScreen by mainViewModel.activeSubScreen.collectAsStateWithLifecycle()
    val currentSong by mainViewModel.currentSong.collectAsStateWithLifecycle()
    val isPlaying by mainViewModel.isPlaying.collectAsStateWithLifecycle()
    val durationMs by mainViewModel.durationMs.collectAsStateWithLifecycle()

    val availableUpdate by mainViewModel.availableUpdate.collectAsStateWithLifecycle()
    val discoveredUpdate by mainViewModel.discoveredUpdate.collectAsStateWithLifecycle()
    val isDownloadingUpdate by mainViewModel.isDownloadingUpdate.collectAsStateWithLifecycle()
    val updateDownloadProgress by mainViewModel.updateDownloadProgress.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mainViewModel.checkForAppUpdatesIfStale()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(15 * 60 * 1000L)
            mainViewModel.checkForAppUpdatesIfStale()
        }
    }

    var showVoiceCommandSheet by remember { mutableStateOf(false) }
    var requestedVoiceMood by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(mainViewModel) {
        mainViewModel.playbackStatusMessage.collect { msg ->
            if (msg.isNotBlank()) {
                snackbarHostState.showSnackbar(msg)
            }
        }
    }

    // Handle Hardware Back Button
    BackHandler(enabled = activeSubScreen != SubScreen.NONE || currentTab != NavItem.HOME) {
        if (activeSubScreen != SubScreen.NONE) {
            mainViewModel.closeSubScreen()
        } else if (currentTab != NavItem.HOME) {
            mainViewModel.selectTab(NavItem.HOME)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (activeSubScreen == SubScreen.NONE && currentTab != NavItem.SETTINGS && currentTab != NavItem.HOME && currentTab != NavItem.SEARCH) {
                FloatingActionButton(
                    onClick = { showVoiceCommandSheet = true },
                    containerColor = colors.primaryAccent,
                    contentColor = colors.mainBackground,
                    shape = CircleShape,
                    modifier = Modifier
                        .padding(bottom = 74.dp)
                        .testTag("fab_voice_command")
                ) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice Commands",
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        },
        bottomBar = {
            if (activeSubScreen == SubScreen.NONE) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Transparent)
                ) {
                    // Persistent Mini Player (collects queue & progress in isolation so background tail updates never recompose parent Scaffold)
                    AnimatedVisibility(
                        visible = currentSong != null,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                    ) {
                        val queue by mainViewModel.queue.collectAsStateWithLifecycle()
                        val queueIndex by mainViewModel.queueIndex.collectAsStateWithLifecycle()
                        MiniPlayer(
                            song = currentSong,
                            nextSong = if (queueIndex in 0 until queue.size - 1) queue[queueIndex + 1] else null,
                            isPlaying = isPlaying,
                            durationMs = durationMs,
                            progressFlow = mainViewModel.currentPositionMs,
                            onPlayPauseClick = { mainViewModel.togglePlayPause() },
                            onNextClick = { mainViewModel.playNext() },
                            onPreviousClick = { mainViewModel.playPrevious() },
                            onClick = { mainViewModel.openSubScreen(SubScreen.NOW_PLAYING) }
                        )
                    }

                    SwarixBottomNavigation(
                        selectedItem = currentTab,
                        onItemSelected = { mainViewModel.selectTab(it) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Main Tab Screens (pointer-isolated while any SubScreen is open to prevent bleed-through)
            val isSubScreenOpen = activeSubScreen != SubScreen.NONE
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isSubScreenOpen) {
                        if (isSubScreenOpen) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
            ) {
                val visitedTabs = remember {
                    mutableStateMapOf<NavItem, Boolean>().apply {
                        put(NavItem.HOME, true)
                    }
                }
                visitedTabs[currentTab] = true

                // Keep visited tabs warm in composition while completely skipping layout/measure/draw for inactive tabs
                TabKeepAliveSlot(
                    isActive = currentTab == NavItem.HOME,
                    visited = visitedTabs[NavItem.HOME] == true
                ) {
                    val allSongs by mainViewModel.allSongs.collectAsStateWithLifecycle()
                    val recentlyPlayed by mainViewModel.recentlyPlayed.collectAsStateWithLifecycle()
                    val playlists by mainViewModel.playlists.collectAsStateWithLifecycle()
                    val friendActivity by mainViewModel.friendActivity.collectAsStateWithLifecycle()
                    val recommendedForYou by mainViewModel.recommendedForYou.collectAsStateWithLifecycle()
                    val topArtists by mainViewModel.topArtistsSpotlight.collectAsStateWithLifecycle()
                    val dailyMixes by mainViewModel.dailyMixes.collectAsStateWithLifecycle()
                    HomeScreen(
                        allSongs = allSongs,
                        recentlyPlayed = recentlyPlayed,
                        playlists = playlists,
                        friendActivity = friendActivity,
                        currentPlayingSong = currentSong,
                        isPlaying = isPlaying,
                        onSongClick = { mainViewModel.playSong(it) },
                        onPlaylistClick = { mainViewModel.openPlaylist(it) },
                        topArtists = topArtists,
                        onArtistSpotlightClick = { artistName, artwork ->
                            mainViewModel.openArtistProfile(artistName, artwork)
                        },
                        onFriendClick = { friend ->
                            val match = allSongs.find { it.id == friend.songId || it.title.equals(friend.songTitle, ignoreCase = true) }
                            if (match != null) {
                                mainViewModel.playSong(match)
                            } else if (allSongs.isNotEmpty()) {
                                mainViewModel.playSong(allSongs.first())
                            }
                        },
                        onOpenStats = { mainViewModel.openSubScreen(SubScreen.STATS) },
                        onArtistClick = { artistName ->
                            mainViewModel.openArtistProfile(artistName, "")
                        },
                        onMoodClick = { mood ->
                            mainViewModel.openMood(mood)
                        },
                        onFavoriteToggle = { mainViewModel.toggleFavorite(it) },
                        onNotificationsClick = {
                            scope.launch {
                                snackbarHostState.showSnackbar("You're all caught up with Swarix releases!")
                            }
                        },
                        onJoinSyncSession = {
                            mainViewModel.openSubScreen(SubScreen.SYNC_SESSION)
                        },
                        onSearchShortcutClick = {
                            mainViewModel.selectTab(NavItem.SEARCH)
                        },
                        onVoiceClick = {
                            showVoiceCommandSheet = true
                        },
                        dailyMixes = dailyMixes,
                        onDailyMixClick = { mix -> mainViewModel.openDailyMix(mix) },
                        onPlayDailyMix = { mix -> mainViewModel.playDailyMix(mix) },
                        onRegenerateDailyMixes = {
                            mainViewModel.regenerateDailyMixes()
                            scope.launch {
                                snackbarHostState.showSnackbar("Refreshed Daily Mixes based on your listening history & mood preferences!")
                            }
                        },
                        recommendedForYou = recommendedForYou,
                        onRefreshRecommendations = {
                            mainViewModel.refreshRecommendedForYou()
                        },
                        timeAwareDaylist = mainViewModel.timeAwareDaylist.collectAsStateWithLifecycle().value,
                        onPlayDaylist = { daylist ->
                            if (daylist.songs.isNotEmpty()) {
                                mainViewModel.playSong(daylist.songs.first(), daylist.songs, sourceOverride = "DAYLIST")
                            }
                        },
                        onRescanLibrary = {
                            mainViewModel.rescanLibrary()
                            scope.launch {
                                snackbarHostState.showSnackbar("Scanning device storage for audio...")
                            }
                        },
                        userName = mainViewModel.userName.collectAsStateWithLifecycle().value,
                        userAvatar = mainViewModel.userAvatar.collectAsStateWithLifecycle().value,
                        onProfileClick = { mainViewModel.selectTab(NavItem.SETTINGS) }
                    )
                }

                TabKeepAliveSlot(
                    isActive = currentTab == NavItem.SEARCH,
                    visited = visitedTabs[NavItem.SEARCH] == true
                ) {
                    val allSongs by mainViewModel.allSongs.collectAsStateWithLifecycle()
                    val playlists by mainViewModel.playlists.collectAsStateWithLifecycle()
                    val recentlyPlayed by mainViewModel.recentlyPlayed.collectAsStateWithLifecycle()
                    val userTasteProfile by mainViewModel.userTasteProfile.collectAsStateWithLifecycle()
                    val personalizationEnabled by mainViewModel.personalizationEnabled.collectAsStateWithLifecycle()
                    SearchScreen(
                        allSongs = allSongs,
                        currentPlayingSong = currentSong,
                        isPlaying = isPlaying,
                        playlists = playlists,
                        recentSearches = mainViewModel.recentSearches.collectAsStateWithLifecycle().value,
                        recentlyPlayed = recentlyPlayed,
                        onlineResults = mainViewModel.onlineSearchResults.collectAsStateWithLifecycle().value,
                        onlinePlaylists = mainViewModel.onlineSearchPlaylists.collectAsStateWithLifecycle().value,
                        onlineAlbums = mainViewModel.onlineSearchAlbums.collectAsStateWithLifecycle().value,
                        isSearchingOnline = mainViewModel.isSearchingOnline.collectAsStateWithLifecycle().value,
                        userProfile = userTasteProfile,
                        personalizationEnabled = personalizationEnabled,
                        onSongClick = { song, queue ->
                            mainViewModel.playSong(
                                song = song,
                                customQueue = queue.ifEmpty { null },
                                sourceOverride = "SEARCH"
                            )
                        },
                        onArtistProfileClick = { name, artwork ->
                            mainViewModel.openArtistProfile(name, artwork)
                        },
                        onArtistClick = { artistName ->
                            mainViewModel.openArtistProfile(artistName, "")
                        },
                        onRemotePlaylistClick = { bundle ->
                            mainViewModel.openRemotePlaylist(bundle)
                        },
                        onOnlineAlbumClick = { album ->
                            mainViewModel.openSearchAlbum(album)
                        },
                        onFavoriteToggle = { mainViewModel.toggleFavorite(it) },
                        onSavePlaylist = { title, songs ->
                            mainViewModel.createPlaylistWithSongs(title, "Curated by Swarix AI Search", songs)
                            scope.launch {
                                snackbarHostState.showSnackbar("Playlist \"$title\" (${songs.size} songs) saved to your Library!")
                            }
                        },
                        onSearch = { mainViewModel.search(it) },
                        onClearRecentSearches = { mainViewModel.clearRecentSearches() }
                    )
                }

                TabKeepAliveSlot(
                    isActive = currentTab == NavItem.AI,
                    visited = visitedTabs[NavItem.AI] == true
                ) {
                    val allSongs by mainViewModel.allSongs.collectAsStateWithLifecycle()
                    val aiMessages by mainViewModel.aiChatMessages.collectAsStateWithLifecycle()
                    val isAiProcessing by mainViewModel.isAiProcessing.collectAsStateWithLifecycle()
                    val selectedAiBlendMode by mainViewModel.selectedAiBlendMode.collectAsStateWithLifecycle()
                    val aiDjMode by mainViewModel.aiDjMode.collectAsStateWithLifecycle()
                    val aiDjCommentary by mainViewModel.aiDjCommentary.collectAsStateWithLifecycle()
                    val timeAwareDaylist by mainViewModel.timeAwareDaylist.collectAsStateWithLifecycle()
                    SwarixAiScreen(
                        catalogSongs = allSongs,
                        currentPlayingSong = currentSong,
                        isPlaying = isPlaying,
                        onPlayPlaylist = { songs ->
                            if (songs.isNotEmpty()) {
                                mainViewModel.playSong(songs.first(), songs, sourceOverride = "AI_COPILOT")
                            }
                        },
                        onSongClick = { mainViewModel.playSong(it, sourceOverride = "AI_COPILOT") },
                        onSavePlaylist = { title, songs ->
                            mainViewModel.createPlaylistWithSongs(title, "Curated by Swarix AI", songs)
                            scope.launch {
                                snackbarHostState.showSnackbar("Playlist \"$title\" (${songs.size} songs) saved to your Library!")
                            }
                        },
                        chatMessages = aiMessages,
                        isProcessing = isAiProcessing,
                        selectedBlendMode = selectedAiBlendMode,
                        aiDjMode = aiDjMode,
                        aiDjCommentary = aiDjCommentary,
                        timeAwareDaylist = timeAwareDaylist,
                        onSelectBlendMode = { mainViewModel.setAiBlendMode(it) },
                        onCycleAiDjMode = {
                            mainViewModel.cycleAiDjMode()
                            scope.launch {
                                snackbarHostState.showSnackbar("Swarix AI DJ Host: ${mainViewModel.aiDjMode.value.displayName}")
                            }
                        },
                        onSendPrompt = { prompt, mode -> mainViewModel.submitAiPrompt(prompt, mode) },
                        onQueueNextPlaylist = { songs ->
                            songs.asReversed().forEach { mainViewModel.playNextInQueue(it) }
                            scope.launch {
                                snackbarHostState.showSnackbar("Added ${songs.size} tracks up next in Queue!")
                            }
                        },
                        onRemoveSongFromMessage = { msgId, songId ->
                            mainViewModel.removeSongFromAiMessage(msgId, songId)
                        },
                        onPlayDaylist = { mix ->
                            if (mix.songs.isNotEmpty()) {
                                mainViewModel.playSong(mix.songs.first(), mix.songs, sourceOverride = "DAYLIST")
                            }
                        }
                    )
                }

                TabKeepAliveSlot(
                    isActive = currentTab == NavItem.LIBRARY,
                    visited = visitedTabs[NavItem.LIBRARY] == true
                ) {
                    val allSongs by mainViewModel.allSongs.collectAsStateWithLifecycle()
                    val favoriteSongs by mainViewModel.favoriteSongs.collectAsStateWithLifecycle()
                    val playlists by mainViewModel.playlists.collectAsStateWithLifecycle()
                    LibraryScreen(
                        allSongs = allSongs,
                        favoriteSongs = favoriteSongs,
                        playlists = playlists,
                        currentPlayingSong = currentSong,
                        isPlaying = isPlaying,
                        onSongClick = { mainViewModel.playSong(it) },
                        onPlaylistClick = { mainViewModel.openPlaylist(it) },
                        onLikedSongsClick = {
                            mainViewModel.openLikedSongs()
                        },
                        onCreatePlaylist = { name, desc ->
                            mainViewModel.createPlaylist(name, desc)
                        },
                        onRescanLibrary = {
                            mainViewModel.rescanLibrary()
                            scope.launch {
                                snackbarHostState.showSnackbar("Scanning device storage for audio...")
                            }
                        },
                        onFavoriteToggle = { mainViewModel.toggleFavorite(it) },
                        recentSearches = mainViewModel.recentSearches.collectAsStateWithLifecycle().value,
                        onSearchQueryClick = { query ->
                            mainViewModel.search(query)
                            mainViewModel.selectTab(NavItem.SEARCH)
                        },
                        cachedSongIds = mainViewModel.cachedSongIds.collectAsStateWithLifecycle().value,
                        onCacheToggle = { song ->
                            if (mainViewModel.cachedSongIds.value.contains(song.id)) {
                                mainViewModel.removeCachedSong(song.id)
                            } else {
                                mainViewModel.cacheSong(song)
                            }
                        },
                        onDeletePlaylist = { playlist ->
                            mainViewModel.deletePlaylist(playlist.id)
                            scope.launch {
                                snackbarHostState.showSnackbar("Playlist \"${playlist.name}\" deleted")
                            }
                        },
                        onArtistClick = { name, art ->
                            mainViewModel.openArtistProfile(name, art)
                        },
                        onAlbumClick = { _, albumSongs ->
                            if (albumSongs.isNotEmpty()) {
                                mainViewModel.playSong(albumSongs.first(), albumSongs)
                            }
                        }
                    )
                }

                TabKeepAliveSlot(
                    isActive = currentTab == NavItem.SETTINGS,
                    visited = visitedTabs[NavItem.SETTINGS] == true
                ) {
                    val recommendationMetrics by mainViewModel.recommendationMetrics.collectAsStateWithLifecycle()
                    val allSongs by mainViewModel.allSongs.collectAsStateWithLifecycle()
                    val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()
                    val audioQuality by mainViewModel.audioQuality.collectAsStateWithLifecycle()
                    val equalizerState by mainViewModel.equalizerState.collectAsStateWithLifecycle()
                    val crossfadeEnabled by mainViewModel.crossfadeEnabled.collectAsStateWithLifecycle()
                    val crossfadeSeconds by mainViewModel.crossfadeSeconds.collectAsStateWithLifecycle()
                    val appleAutomixEnabled by mainViewModel.appleAutomixEnabled.collectAsStateWithLifecycle()
                    val appleAutomixSeconds by mainViewModel.appleAutomixSeconds.collectAsStateWithLifecycle()
                    val sleepTimerMinutesRemaining by mainViewModel.sleepTimerMinutesRemaining.collectAsStateWithLifecycle()
                    val sleepTimerSecondsRemaining by mainViewModel.sleepTimerSecondsRemaining.collectAsStateWithLifecycle()
                    val isSleepTimerFading by mainViewModel.isSleepTimerFading.collectAsStateWithLifecycle()
                    val sleepTimerFadeSeconds by mainViewModel.sleepTimerFadeSeconds.collectAsStateWithLifecycle()
                    val language by mainViewModel.language.collectAsStateWithLifecycle()
                    val region by mainViewModel.region.collectAsStateWithLifecycle()
                    val batteryLevel by mainViewModel.batteryLevel.collectAsStateWithLifecycle()
                    val isLowBattery by mainViewModel.isLowBattery.collectAsStateWithLifecycle()
                    val isBatterySaverEngaged by mainViewModel.isBatterySaverEngaged.collectAsStateWithLifecycle()
                    val bassHapticsEnabled by mainViewModel.bassHapticsEnabled.collectAsStateWithLifecycle()
                    val bassHapticsIntensity by mainViewModel.bassHapticsIntensity.collectAsStateWithLifecycle()
                    val audioNormalizationEnabled by mainViewModel.audioNormalizationEnabled.collectAsStateWithLifecycle()
                    val smartAutoplayEnabled by mainViewModel.smartAutoplayEnabled.collectAsStateWithLifecycle()
                    val personalizationEnabled by mainViewModel.personalizationEnabled.collectAsStateWithLifecycle()
                    val explorationRatePct by mainViewModel.explorationRatePct.collectAsStateWithLifecycle()
                    SettingsScreen(
                        currentTheme = themeMode,
                        audioQuality = audioQuality,
                        equalizerPresetName = equalizerState.presetName,
                        isEqualizerEnabled = equalizerState.isEnabled,
                        userName = mainViewModel.userName.collectAsStateWithLifecycle().value,
                        userAvatar = mainViewModel.userAvatar.collectAsStateWithLifecycle().value,
                        onUpdateProfile = { name, avatar -> mainViewModel.updateUserProfile(name, avatar) },
                        crossfadeEnabled = crossfadeEnabled,
                        crossfadeSeconds = crossfadeSeconds,
                        appleAutomixEnabled = appleAutomixEnabled,
                        appleAutomixSeconds = appleAutomixSeconds,
                        onToggleAppleAutomix = { mainViewModel.setAppleAutomixEnabled(it) },
                        onAppleAutomixSecondsChange = { mainViewModel.setAppleAutomixSeconds(it) },
                        sleepTimerMinutesRemaining = sleepTimerMinutesRemaining,
                        sleepTimerSecondsRemaining = sleepTimerSecondsRemaining,
                        isSleepTimerFading = isSleepTimerFading,
                        sleepTimerFadeSeconds = sleepTimerFadeSeconds,
                        language = language,
                        region = region,
                        onThemeChange = { mainViewModel.setThemeMode(it) },
                        onAudioQualityChange = { mainViewModel.setAudioQuality(it) },
                        onOpenEqualizer = { mainViewModel.openSubScreen(SubScreen.EQUALIZER) },
                        onOpenCrossfade = { mainViewModel.openSubScreen(SubScreen.CROSSFADE) },
                        onOpenDownloads = { mainViewModel.openSubScreen(SubScreen.DOWNLOADS) },
                        onSetSleepTimer = { mins, fadeSecs, isEnd ->
                            mainViewModel.setSleepTimer(mins, fadeSecs, isEnd)
                            scope.launch {
                                val msg = if (isEnd) {
                                    "Sleep timer set for end of track (fading volume over last ${fadeSecs}s)"
                                } else if (mins > 0) {
                                    "Sleep timer set for $mins min (fading volume over last ${fadeSecs}s)"
                                } else {
                                    "Sleep timer turned off"
                                }
                                snackbarHostState.showSnackbar(msg)
                            }
                        },
                        onCancelSleepTimer = {
                            mainViewModel.cancelSleepTimer()
                            scope.launch {
                                snackbarHostState.showSnackbar("Sleep timer turned off")
                            }
                        },
                        onAddSleepTimerMinutes = { mins ->
                            mainViewModel.addSleepTimerMinutes(mins)
                            scope.launch {
                                snackbarHostState.showSnackbar("Added $mins minutes to sleep timer")
                            }
                        },
                        onClearHistory = {
                            mainViewModel.clearHistory()
                            scope.launch {
                                snackbarHostState.showSnackbar("Playback history cleared.")
                            }
                        },
                        onLanguageChange = { mainViewModel.setLanguage(it) },
                        onRegionChange = { mainViewModel.setRegion(it) },
                        batterySaverEnabled = mainViewModel.batterySaverEnabled.collectAsStateWithLifecycle().value,
                        onBatterySaverToggle = { mainViewModel.setBatterySaverEnabled(it) },
                        batteryLevel = batteryLevel,
                        isLowBattery = isLowBattery,
                        isBatterySaverEngaged = isBatterySaverEngaged,
                        offlineModeEnabled = mainViewModel.offlineModeEnabled.collectAsStateWithLifecycle().value,
                        onOfflineModeToggle = { mainViewModel.setOfflineModeEnabled(it) },
                        bassHapticsEnabled = bassHapticsEnabled,
                        bassHapticsIntensity = bassHapticsIntensity,
                        onBassHapticsToggle = { mainViewModel.setBassHapticsEnabled(it) },
                        onBassHapticsIntensityChange = { mainViewModel.setBassHapticsIntensity(it) },
                        library = allSongs,
                        voiceCommandHistory = mainViewModel.voiceCommandHistory.collectAsStateWithLifecycle().value,
                        onRetriggerVoiceCommand = { item ->
                            mainViewModel.retriggerVoiceCommand(
                                item = item,
                                onOpenMoodRadio = { mood ->
                                    requestedVoiceMood = mood
                                    mainViewModel.openSubScreen(SubScreen.MOOD_RADIO)
                                },
                                onOpenEqualizer = {
                                    mainViewModel.openSubScreen(SubScreen.EQUALIZER)
                                }
                            )
                            scope.launch {
                                snackbarHostState.showSnackbar("Re-triggered: \"${item.spokenText}\"")
                            }
                        },
                        onClearVoiceCommandHistory = {
                            mainViewModel.clearVoiceCommandHistory()
                            scope.launch {
                                snackbarHostState.showSnackbar("Voice command history cleared.")
                            }
                        },
                        playbackHealthStatus = mainViewModel.playbackHealthStatus.collectAsStateWithLifecycle().value,
                        playbackRecoveryCount = mainViewModel.playbackRecoveryCount.collectAsStateWithLifecycle().value,
                        onResetPlayer = {
                            mainViewModel.resetPlayer()
                            scope.launch {
                                snackbarHostState.showSnackbar("ExoPlayer reset and audio buffers flushed.")
                            }
                        },
                        onOpenDiagnostics = {
                            mainViewModel.openSubScreen(SubScreen.DIAGNOSTICS)
                        },
                        isAudioNormalizationEnabled = audioNormalizationEnabled,
                        onToggleAudioNormalization = { mainViewModel.setAudioNormalizationEnabled(it) },
                        isSmartAutoplayEnabled = smartAutoplayEnabled,
                        onToggleSmartAutoplay = { mainViewModel.setSmartAutoplayEnabled(it) },
                        isPersonalizationEnabled = personalizationEnabled,
                        onTogglePersonalization = { mainViewModel.setPersonalizationEnabled(it) },
                        explorationRatePct = explorationRatePct,
                        onExplorationRateChange = { mainViewModel.setExplorationRatePct(it) },
                        recommendationMetrics = recommendationMetrics,
                        aiDjMode = mainViewModel.aiDjMode.collectAsStateWithLifecycle().value,
                        onAiDjModeChange = { mode -> mainViewModel.setAiDjMode(mode) },
                        onCheckForUpdates = { mainViewModel.checkForAppUpdates(isManual = true, context = context) },
                        onBackClick = { mainViewModel.selectTab(NavItem.HOME) }
                    )
                }
            }

            // Touch barrier preventing any tap/scroll bleed-through onto underlying tabs while SubScreens animate
            if (isSubScreenOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        }
                )
            }

            // Floating Live Screen Update Banner whenever a newer Swarix release is detected
            val bannerUpdate = discoveredUpdate
            if (bannerUpdate != null && availableUpdate == null && activeSubScreen == SubScreen.NONE) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF191A21).copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.65f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .fillMaxWidth()
                        .clickable { mainViewModel.reopenUpdateDialog() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.SystemUpdate,
                                contentDescription = "Update",
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Swarix v${bannerUpdate.latestVersion} Ready",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Tap to update immediately",
                                    color = colors.primaryAccent,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(99.dp),
                            color = colors.primaryAccent
                        ) {
                            Text(
                                text = "Update",
                                color = Color(0xFF111216),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Sub Screens with Expressive Slide & Fade Transitions
            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.NOW_PLAYING,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                val isShuffle by mainViewModel.isShuffle.collectAsStateWithLifecycle()
                val repeatMode by mainViewModel.repeatMode.collectAsStateWithLifecycle()
                val isSleepTimerFading by mainViewModel.isSleepTimerFading.collectAsStateWithLifecycle()
                val bassHapticsEnabled by mainViewModel.bassHapticsEnabled.collectAsStateWithLifecycle()
                val allSongs by mainViewModel.allSongs.collectAsStateWithLifecycle()
                val isDspEnabled by mainViewModel.isDspEnabled.collectAsStateWithLifecycle()
                val cachedSongIds by mainViewModel.cachedSongIds.collectAsStateWithLifecycle()
                val userTasteProfile by mainViewModel.userTasteProfile.collectAsStateWithLifecycle()
                val personalizationEnabled by mainViewModel.personalizationEnabled.collectAsStateWithLifecycle()
                val soundstageMode by mainViewModel.soundstageMode.collectAsStateWithLifecycle()
                val queue by mainViewModel.queue.collectAsStateWithLifecycle()
                val queueIndex by mainViewModel.queueIndex.collectAsStateWithLifecycle()
                val smartAutoplayEnabled by mainViewModel.smartAutoplayEnabled.collectAsStateWithLifecycle()
                val sessionHistorySnapshot = remember(currentSong?.id, queueIndex) {
                    mainViewModel.playerManager.getSessionHistory()
                }
                NowPlayingScreen(
                    song = currentSong,
                    isPlaying = isPlaying,
                    progressFlow = mainViewModel.currentPositionMs,
                    durationMs = durationMs,
                    isShuffle = isShuffle,
                    repeatMode = repeatMode,
                    onPlayPauseClick = { mainViewModel.togglePlayPause() },
                    onPreviousClick = { mainViewModel.playPrevious() },
                    onNextClick = { mainViewModel.playNext() },
                    onSeek = { mainViewModel.seekTo(it) },
                    onShuffleToggle = { mainViewModel.toggleShuffle() },
                    onRepeatToggle = { mainViewModel.cycleRepeatMode() },
                    onFavoriteToggle = { mainViewModel.toggleFavorite(it) },
                    onCollapse = { mainViewModel.closeSubScreen() },
                    onOpenQueue = { mainViewModel.openSubScreen(SubScreen.QUEUE) },
                    onOpenLyrics = { mainViewModel.openSubScreen(SubScreen.LYRICS) },
                    onOpenEqualizer = { mainViewModel.openSubScreen(SubScreen.EQUALIZER) },
                    sleepTimerSecondsRemaining = mainViewModel.sleepTimerSecondsRemaining.collectAsStateWithLifecycle().value,
                    isSleepTimerFading = isSleepTimerFading,
                    onSetSleepTimer = { mins, fadeSecs, isEnd ->
                        mainViewModel.setSleepTimer(mins, fadeSecs, isEnd)
                        scope.launch {
                            val msg = if (isEnd) "Sleep timer set for end of track (fading volume over last ${fadeSecs}s)"
                                      else "Sleep timer set for $mins min (fading volume over last ${fadeSecs}s)"
                            snackbarHostState.showSnackbar(msg)
                        }
                    },
                    onCancelSleepTimer = {
                        mainViewModel.cancelSleepTimer()
                        scope.launch {
                            snackbarHostState.showSnackbar("Sleep timer turned off")
                        }
                    },
                    onAddSleepTimerMinutes = { mins ->
                        mainViewModel.addSleepTimerMinutes(mins)
                        scope.launch {
                            snackbarHostState.showSnackbar("Added $mins minutes to sleep timer")
                        }
                    },
                    bassHapticsEnabled = bassHapticsEnabled,
                    onToggleBassHaptics = {
                        val next = !bassHapticsEnabled
                        mainViewModel.setBassHapticsEnabled(next)
                        scope.launch {
                            snackbarHostState.showSnackbar(if (next) "Bass Haptics enabled" else "Bass Haptics disabled")
                        }
                    },
                    onSmartShuffle = {
                        mainViewModel.smartShuffleQueue { success, msg ->
                            scope.launch {
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                    allSongs = allSongs,
                    onSongSelected = { mainViewModel.playSong(it, sourceOverride = "RECOMMENDATION") },
                    isBatterySaverEngaged = mainViewModel.isBatterySaverEngaged.collectAsStateWithLifecycle().value,
                    isDspEnabled = isDspEnabled,
                    onToggleDsp = {
                        val active = mainViewModel.toggleDsp()
                        scope.launch {
                            snackbarHostState.showSnackbar(if (active) "8K DSP Sound Engine: Active" else "8K DSP Sound Engine: Bypassed")
                        }
                    },
                    isSongCached = cachedSongIds.contains(currentSong?.id),
                    onToggleDownload = { song ->
                        if (cachedSongIds.contains(song.id)) {
                            mainViewModel.removeCachedSong(song.id)
                            scope.launch { snackbarHostState.showSnackbar("Removed \"${song.title}\" from offline storage") }
                        } else {
                            mainViewModel.cacheSong(song)
                            scope.launch { snackbarHostState.showSnackbar("Downloading \"${song.title}\" in 320kbps Original Lossless quality...") }
                        }
                    },
                    userProfile = userTasteProfile,
                    sessionHistory = sessionHistorySnapshot,
                    personalizationEnabled = personalizationEnabled,
                    onDislikeSong = { disliked ->
                        mainViewModel.dislikeSong(disliked)
                        scope.launch {
                            snackbarHostState.showSnackbar("Won't recommend \"${disliked.title}\" again")
                        }
                    },
                    onRecommendationClicked = { seedId, recSong, filterMode ->
                        mainViewModel.recordRecommendationClicked(seedId, recSong, filterMode)
                    },
                    selectedSoundstageMode = soundstageMode,
                    onSoundstageModeSelected = { mode ->
                        mainViewModel.selectSoundstageMode(mode)
                        scope.launch {
                            snackbarHostState.showSnackbar("Soundstage locked to: $mode")
                        }
                    },
                    queue = queue,
                    queueIndex = queueIndex,
                    smartAutoplayEnabled = smartAutoplayEnabled,
                    onToggleSmartAutoplay = { mainViewModel.setSmartAutoplayEnabled(it) },
                    onRemoveFromQueue = { mainViewModel.removeFromQueue(it) }
                )
            }

            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.QUEUE,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                val isSmartShuffling by mainViewModel.isSmartShuffling.collectAsStateWithLifecycle()
                val queue by mainViewModel.queue.collectAsStateWithLifecycle()
                val queueIndex by mainViewModel.queueIndex.collectAsStateWithLifecycle()
                val smartAutoplayEnabled by mainViewModel.smartAutoplayEnabled.collectAsStateWithLifecycle()
                PlayQueueScreen(
                    currentSong = currentSong,
                    queue = queue,
                    queueIndex = queueIndex,
                    isPlaying = isPlaying,
                    onSongClick = { mainViewModel.playSong(it, queue) },
                    onRemoveFromQueue = { mainViewModel.removeFromQueue(it) },
                    onClearQueue = { mainViewModel.clearQueue() },
                    onShuffleQueue = { mainViewModel.toggleShuffle() },
                    onSmartShuffle = {
                        mainViewModel.smartShuffleQueue { success, msg ->
                            scope.launch {
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                    isSmartShuffling = isSmartShuffling,
                    isAutoplayEnabled = smartAutoplayEnabled,
                    onToggleAutoplay = { mainViewModel.setSmartAutoplayEnabled(it) },
                    onReorderQueue = { from, to -> mainViewModel.reorderQueue(from, to) },
                    onBackClick = { mainViewModel.closeSubScreen() }
                )
            }

            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.LYRICS,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                LyricsScreen(
                    song = currentSong,
                    progressFlow = mainViewModel.currentPositionMs,
                    durationMs = durationMs,
                    onBackClick = { mainViewModel.closeSubScreen() },
                    onOpenQueue = { mainViewModel.openSubScreen(SubScreen.QUEUE) },
                    onSeek = { mainViewModel.seekTo(it) },
                    onToggleKaraoke = { active -> mainViewModel.setKaraokeMode(active) }
                )
            }

            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.EQUALIZER,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                val customPresets by mainViewModel.customPresets.collectAsStateWithLifecycle()
                val equalizerState by mainViewModel.equalizerState.collectAsStateWithLifecycle()
                val audioNormalizationEnabled by mainViewModel.audioNormalizationEnabled.collectAsStateWithLifecycle()
                EqualizerScreen(
                    equalizerState = equalizerState,
                    currentSong = currentSong,
                    onStateChange = { mainViewModel.updateEqualizer(it) },
                    onTriggerVoiceCommand = { showVoiceCommandSheet = true },
                    onBackClick = { mainViewModel.closeSubScreen() },
                    isAudioNormalizationEnabled = audioNormalizationEnabled,
                    onToggleAudioNormalization = { mainViewModel.setAudioNormalizationEnabled(it) },
                    customPresets = customPresets,
                    onSaveCustomPreset = { name, bands, bass, virt -> mainViewModel.saveCustomPreset(name, bands, bass, virt) },
                    onDeleteCustomPreset = { name -> mainViewModel.deleteCustomPreset(name) }
                )
            }

            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.DOWNLOADS,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                val cachedSongs by mainViewModel.cachedSongs.collectAsStateWithLifecycle()
                DownloadsScreen(
                    downloadedSongs = cachedSongs,
                    currentPlayingSong = currentSong,
                    isPlaying = isPlaying,
                    onSongClick = { mainViewModel.playSong(it, cachedSongs) },
                    onBackClick = { mainViewModel.closeSubScreen() }
                )
            }

            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.SYNC_SESSION,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                val currentSyncSong by mainViewModel.currentSyncSong.collectAsStateWithLifecycle()
                SyncSessionScreen(
                    currentSong = currentSyncSong,
                    isPlaying = isPlaying,
                    onPlayPauseClick = { mainViewModel.togglePlayPause() },
                    onLeaveSession = { mainViewModel.closeSubScreen() },
                    onBackClick = { mainViewModel.closeSubScreen() }
                )
            }

            val selectedPlaylist by mainViewModel.selectedPlaylist.collectAsStateWithLifecycle()
            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.PLAYLIST_DETAIL && selectedPlaylist != null,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                selectedPlaylist?.let { playlist ->
                    val playlistSongs by mainViewModel.playlistSongs.collectAsStateWithLifecycle()
                    val isBatchDownloading by mainViewModel.isBatchDownloading.collectAsStateWithLifecycle()
                    val batchDownloadProgress by mainViewModel.batchDownloadProgress.collectAsStateWithLifecycle()
                    PlaylistDetailScreen(
                        playlist = playlist,
                        songs = playlistSongs,
                        currentPlayingSong = currentSong,
                        isPlaying = isPlaying,
                        onSongClick = { mainViewModel.playSong(it, playlistSongs) },
                        onPlayAll = {
                            if (playlistSongs.isNotEmpty()) {
                                mainViewModel.playSong(playlistSongs.first(), playlistSongs)
                            }
                        },
                        onShuffleAll = {
                            if (playlistSongs.isNotEmpty()) {
                                val shuffled = playlistSongs.shuffled()
                                mainViewModel.playSong(shuffled.first(), shuffled)
                            }
                        },
                        onFavoriteToggle = { mainViewModel.toggleFavorite(it) },
                        onBackClick = { mainViewModel.closeSubScreen() },
                        onDownloadAll = { songsToDownload ->
                            mainViewModel.downloadSongsBatch(songsToDownload)
                            scope.launch {
                                snackbarHostState.showSnackbar("Downloading ${songsToDownload.size} songs for offline listening...")
                            }
                        },
                        isBatchDownloading = isBatchDownloading,
                        batchProgress = batchDownloadProgress,
                        onDeletePlaylist = {
                            mainViewModel.deletePlaylist(playlist.id)
                            mainViewModel.closeSubScreen()
                            scope.launch {
                                snackbarHostState.showSnackbar("Playlist \"${playlist.name}\" deleted")
                            }
                        }
                    )
                }
            }

            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.STATS,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                val listeningStats by mainViewModel.listeningStats.collectAsStateWithLifecycle()
                ListeningStatsScreen(
                    stats = listeningStats,
                    currentPlayingSong = currentSong,
                    isPlaying = isPlaying,
                    onPlaySong = { song, queue -> mainViewModel.playSong(song, queue) },
                    onPlayAllTopSongs = { songs ->
                        if (songs.isNotEmpty()) {
                            mainViewModel.playSong(songs.first(), songs)
                        }
                    },
                    onBackClick = { mainViewModel.closeSubScreen() }
                )
            }

            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.MOOD_RADIO,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                val moodRadioVm: MoodRadioViewModel = viewModel()
                val allSongs by mainViewModel.allSongs.collectAsStateWithLifecycle()
                androidx.compose.runtime.LaunchedEffect(requestedVoiceMood) {
                    requestedVoiceMood?.let { mood ->
                        moodRadioVm.selectMood(mood)
                        moodRadioVm.generateMoodPlaylist(mood, allSongs) { playlist ->
                            if (playlist.isNotEmpty()) {
                                mainViewModel.playSong(playlist.first(), playlist)
                            }
                        }
                        requestedVoiceMood = null
                    }
                }
                MoodRadioScreen(
                    viewModel = moodRadioVm,
                    library = allSongs,
                    onSongClick = { song, playlist ->
                        mainViewModel.playSong(song, playlist)
                    },
                    onPlayAll = { playlist ->
                        if (playlist.isNotEmpty()) {
                            mainViewModel.playSong(playlist.first(), playlist)
                        }
                    },
                    onExportM3u = {
                        moodRadioVm.exportCurrentMoodPlaylist(context) { _, msg ->
                            scope.launch {
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                    onTriggerVoiceCommand = { showVoiceCommandSheet = true },
                    onBackClick = { mainViewModel.closeSubScreen() }
                )
            }
            
            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.CROSSFADE,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                val crossfadeEnabled by mainViewModel.crossfadeEnabled.collectAsStateWithLifecycle()
                val crossfadeSeconds by mainViewModel.crossfadeSeconds.collectAsStateWithLifecycle()
                val appleAutomixEnabled by mainViewModel.appleAutomixEnabled.collectAsStateWithLifecycle()
                val appleAutomixSeconds by mainViewModel.appleAutomixSeconds.collectAsStateWithLifecycle()
                val gaplessPlayback by mainViewModel.gaplessPlayback.collectAsStateWithLifecycle()
                CrossfadeSettingsScreen(
                    crossfadeEnabled = crossfadeEnabled,
                    crossfadeSeconds = crossfadeSeconds,
                    gaplessEnabled = gaplessPlayback,
                    onCrossfadeToggle = { mainViewModel.setCrossfadeEnabled(it) },
                    onCrossfadeSecondsChange = { mainViewModel.setCrossfadeSeconds(it) },
                    onGaplessToggle = { mainViewModel.setGaplessPlayback(it) },
                    onPreviewCrossfade = { mainViewModel.previewCrossfade(it) },
                    onBackClick = { mainViewModel.closeSubScreen() },
                    appleAutomixEnabled = appleAutomixEnabled,
                    appleAutomixSeconds = appleAutomixSeconds,
                    onAppleAutomixToggle = { mainViewModel.setAppleAutomixEnabled(it) },
                    onAppleAutomixSecondsChange = { mainViewModel.setAppleAutomixSeconds(it) }
                )
            }
            
            val selectedArtist by mainViewModel.selectedArtist.collectAsStateWithLifecycle()
            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.ARTIST_PROFILE && selectedArtist != null,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                selectedArtist?.let { artist ->
                    val allSongs by mainViewModel.allSongs.collectAsStateWithLifecycle()
                    val isBatchDownloading by mainViewModel.isBatchDownloading.collectAsStateWithLifecycle()
                    val batchDownloadProgress by mainViewModel.batchDownloadProgress.collectAsStateWithLifecycle()
                    val artistTracks = mainViewModel.artistProfileSongs.collectAsStateWithLifecycle().value
                        .ifEmpty { allSongs.filter { it.artist.contains(artist.first, ignoreCase = true) } }
                    val artistAlbums = mainViewModel.artistProfileAlbums.collectAsStateWithLifecycle().value
                    val artistPlaylists = mainViewModel.artistProfilePlaylists.collectAsStateWithLifecycle().value
                    val isLoadingArtistCatalog = mainViewModel.isLoadingArtistCatalog.collectAsStateWithLifecycle().value
                    ArtistProfileScreen(
                        artistName = artist.first,
                        artistArtworkUri = artist.second,
                        artistSongs = artistTracks,
                        artistAlbums = artistAlbums,
                        artistPlaylists = artistPlaylists,
                        isLoadingCatalog = isLoadingArtistCatalog,
                        onAlbumClick = { album -> mainViewModel.openArtistAlbum(album, artist.first) },
                        onPlaylistClick = { bundle -> mainViewModel.openRemotePlaylist(bundle) },
                        onSongClick = { mainViewModel.playSong(it, artistTracks) },
                        onFavoriteToggle = { mainViewModel.toggleFavorite(it) },
                        onPlayAll = { tracks -> if (tracks.isNotEmpty()) mainViewModel.playSong(tracks.first(), tracks) },
                        onShuffleAll = { tracks ->
                            val shf = tracks.shuffled()
                            if (shf.isNotEmpty()) mainViewModel.playSong(shf.first(), shf)
                        },
                        onRelatedArtistClick = { name, art -> mainViewModel.openArtistProfile(name, art) },
                        onDownloadAll = { tracks ->
                            mainViewModel.downloadSongsBatch(tracks)
                            scope.launch {
                                snackbarHostState.showSnackbar("Downloading ${tracks.size} songs by ${artist.first} offline...")
                            }
                        },
                        isBatchDownloading = isBatchDownloading,
                        batchProgress = batchDownloadProgress,
                        onBackClick = { mainViewModel.closeSubScreen() }
                    )
                }
            }

            AnimatedVisibility(
                visible = activeSubScreen == SubScreen.DIAGNOSTICS,
                enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(160)) + fadeIn(animationSpec = tween(130)),
                exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(120)) + fadeOut(animationSpec = tween(100))
            ) {
                com.example.ui.screens.settings.PlaybackDiagnosticsScreen(
                    healthStatus = mainViewModel.playbackHealthStatus.collectAsStateWithLifecycle().value,
                    recoveryCount = mainViewModel.playbackRecoveryCount.collectAsStateWithLifecycle().value,
                    currentSong = currentSong,
                    progressFlow = mainViewModel.currentPositionMs,
                    durationMs = durationMs,
                    isPlaying = isPlaying,
                    logs = mainViewModel.getDiagnosticLogs(),
                    onResetPlayer = {
                        mainViewModel.resetPlayer()
                        scope.launch {
                            snackbarHostState.showSnackbar("ExoPlayer reset and audio buffers flushed.")
                        }
                    },
                    onDumpLogs = {
                        mainViewModel.dumpDiagnosticLogs()
                        scope.launch {
                            snackbarHostState.showSnackbar("Dumped diagnostic logs to Logcat.")
                        }
                    },
                    onBackClick = { mainViewModel.closeSubScreen() }
                )
            }
        }
    }

    if (showVoiceCommandSheet) {
        val equalizerState by mainViewModel.equalizerState.collectAsStateWithLifecycle()
        VoiceCommandSheet(
            voiceManager = mainViewModel.voiceCommandManager,
            currentEqualizerState = equalizerState,
            onCommandExecuted = { result ->
                mainViewModel.executeVoiceCommand(
                    result = result,
                    onOpenMoodRadio = { mood ->
                        showVoiceCommandSheet = false
                        requestedVoiceMood = mood
                        mainViewModel.openSubScreen(SubScreen.MOOD_RADIO)
                    },
                    onOpenEqualizer = {
                        showVoiceCommandSheet = false
                        mainViewModel.openSubScreen(SubScreen.EQUALIZER)
                    }
                )
                mainViewModel.recordVoiceCommand(mainViewModel.voiceCommandManager.recognizedText.value.ifBlank { "Voice Interaction" }, result)
                scope.launch {
                    val msg = when (result) {
                        is com.example.speech.VoiceCommandResult.MoodRadio -> "Starting ${result.mood} Mood Radio..."
                        is com.example.speech.VoiceCommandResult.Equalizer -> result.message
                        is com.example.speech.VoiceCommandResult.PlaybackAction -> result.message
                        is com.example.speech.VoiceCommandResult.AiCopilotQuery -> {
                            showVoiceCommandSheet = false
                            mainViewModel.selectTab(com.example.ui.components.NavItem.AI)
                            result.message
                        }
                        is com.example.speech.VoiceCommandResult.Unrecognized -> result.suggestion
                    }
                    snackbarHostState.showSnackbar(msg)
                }
            },
            onDismiss = { showVoiceCommandSheet = false }
        )
    }

    if (availableUpdate != null) {
        com.example.ui.components.AppUpdateDialog(
            updateInfo = availableUpdate!!,
            isDownloading = isDownloadingUpdate,
            downloadProgress = updateDownloadProgress,
            onConfirmUpdate = { mainViewModel.startUpdate(context) },
            onDismiss = { mainViewModel.dismissUpdateDialog() }
        )
    }
}

@Composable
private fun TabKeepAliveSlot(
    isActive: Boolean,
    visited: Boolean,
    content: @Composable () -> Unit
) {
    if (!visited && !isActive) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isActive) {
                    Modifier
                } else {
                    Modifier.layout { _, _ -> layout(0, 0) {} }
                }
            )
    ) {
        content()
    }
}
