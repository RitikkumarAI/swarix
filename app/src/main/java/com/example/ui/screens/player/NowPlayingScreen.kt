package com.example.ui.screens.player

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.ThumbDownOffAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.core.model.Song
import com.example.core.recommendation.RecommendationFilter
import com.example.core.recommendation.SmartRecommendationEngine
import com.example.core.recommendation.SpotifyTwoTowerModel
import com.example.core.recommendation.UserTasteProfile
import com.example.playback.RepeatMode
import com.example.ui.components.AudioDevicePickerDialog
import com.example.ui.components.AudioQualitySpecsDialog
import com.example.ui.components.SleepTimerDialog
import com.example.ui.components.VisualWaveformComponent
import com.example.ui.components.bouncyClick
import com.example.ui.screens.lyrics.LyricsService
import com.example.ui.screens.lyrics.SynchronizedLyricLine
import com.example.ui.theme.LocalSwarixColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

private enum class NowPlayingSubView {
    PLAYER,
    UP_NEXT,
    SONG_RADIO,
    MORE_LIKE_THIS,
    LYRICS
}

private val ChampagneGold = Color(0xFFEED08E)
private val EmeraldBright = Color(0xFF1ED760)
private val AquaTeal = Color(0xFF6ED0C9)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    song: Song?,
    isPlaying: Boolean,
    progressMs: Long = 0L,
    durationMs: Long,
    isShuffle: Boolean,
    repeatMode: RepeatMode,
    onPlayPauseClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onNextClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onFavoriteToggle: (Song) -> Unit,
    onCollapse: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenEqualizer: () -> Unit,
    sleepTimerSecondsRemaining: Int = 0,
    isSleepTimerFading: Boolean = false,
    onSetSleepTimer: ((minutes: Int, fadeSeconds: Int, isEndOfTrack: Boolean) -> Unit)? = null,
    onCancelSleepTimer: (() -> Unit)? = null,
    onAddSleepTimerMinutes: ((Int) -> Unit)? = null,
    bassHapticsEnabled: Boolean = false,
    onToggleBassHaptics: (() -> Unit)? = null,
    onSmartShuffle: (() -> Unit)? = null,
    allSongs: List<Song> = emptyList(),
    onSongSelected: ((Song) -> Unit)? = null,
    isBatterySaverEngaged: Boolean = false,
    isDspEnabled: Boolean = false,
    onToggleDsp: () -> Unit = {},
    isSongCached: Boolean = false,
    onToggleDownload: ((Song) -> Unit)? = null,
    userProfile: UserTasteProfile? = null,
    sessionHistory: List<Song> = emptyList(),
    personalizationEnabled: Boolean = true,
    onDislikeSong: ((Song) -> Unit)? = null,
    onRecommendationClicked: ((seedSongId: String, recommendedSong: Song, filterMode: String) -> Unit)? = null,
    selectedSoundstageMode: String = "24-bit 96kHz Lossless",
    onSoundstageModeSelected: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    progressFlow: StateFlow<Long>? = null,
    queue: List<Song> = emptyList(),
    queueIndex: Int = 0,
    smartAutoplayEnabled: Boolean = true,
    onToggleSmartAutoplay: ((Boolean) -> Unit)? = null,
    onRemoveFromQueue: ((Int) -> Unit)? = null
) {
    if (song == null) return
    val context = LocalContext.current
    val colors = LocalSwarixColors.current

    var subView by remember { mutableStateOf(NowPlayingSubView.PLAYER) }
    var showMenu by remember { mutableStateOf(false) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showQualitySpecs by remember { mutableStateOf(false) }
    var currentDeviceId by remember { mutableStateOf("phone") }
    var currentSleepMinutes by remember { mutableIntStateOf(0) }
    var showListenTogetherDialog by remember { mutableStateOf(false) }
    var activeListenSessionId by remember { mutableStateOf<String?>(null) }

    // Lyrics inline font scaling & manual refresh
    var lyricsFontScale by remember { mutableFloatStateOf(1.05f) }
    var lyricsRefreshKey by remember(song.id) { mutableIntStateOf(0) }

    // Spotify & YouTube Music Smart Recommendations State
    var selectedRecFilter by remember { mutableStateOf(RecommendationFilter.ALL) }
    var onlineRadioSongs by remember(song.id) { mutableStateOf<List<Song>>(emptyList()) }
    var dismissedRecIds by remember(song.id) { mutableStateOf<Set<String>>(emptySet()) }
    var recRefreshTrigger by remember(song.id) { mutableIntStateOf(0) }
    var isLoadingRecommendations by remember(song.id) { mutableStateOf(false) }

    var testQualityMode by remember(selectedSoundstageMode) { mutableStateOf(selectedSoundstageMode) }
    var isTestingAudio by remember { mutableStateOf(false) }

    BackHandler(enabled = subView != NowPlayingSubView.PLAYER) {
        subView = NowPlayingSubView.PLAYER
    }

    val effectiveFilter = when (subView) {
        NowPlayingSubView.MORE_LIKE_THIS -> RecommendationFilter.SIMILAR_VIBE
        NowPlayingSubView.SONG_RADIO -> RecommendationFilter.ALL
        else -> selectedRecFilter
    }

    val localRecommendations by produceState(
        initialValue = emptyList<Song>(),
        song.id, allSongs, effectiveFilter, userProfile, personalizationEnabled, dismissedRecIds
    ) {
        value = withContext(Dispatchers.Default) {
            val eligibleLocal = if (dismissedRecIds.isEmpty()) allSongs else allSongs.filterNot { it.id in dismissedRecIds }
            SmartRecommendationEngine.getRankedRecommendations(
                baseSong = song,
                pool = eligibleLocal,
                filter = effectiveFilter,
                limit = 14,
                userProfile = userProfile,
                sessionHistory = sessionHistory,
                personalizationEnabled = personalizationEnabled
            )
        }
    }

    val displayRecommendations by produceState(
        initialValue = emptyList<Song>(),
        song.id, localRecommendations, onlineRadioSongs, effectiveFilter, userProfile, personalizationEnabled, dismissedRecIds
    ) {
        value = withContext(Dispatchers.Default) {
            val merged = (localRecommendations + onlineRadioSongs)
                .distinctBy { it.id }
                .filterNot { it.id in dismissedRecIds }
            SmartRecommendationEngine.getRankedRecommendations(
                baseSong = song,
                pool = merged,
                filter = effectiveFilter,
                limit = 14,
                userProfile = userProfile,
                sessionHistory = sessionHistory,
                personalizationEnabled = personalizationEnabled
            )
        }
    }

    LaunchedEffect(song.id, recRefreshTrigger) {
        isLoadingRecommendations = true
        try {
            val fetched = SmartRecommendationEngine.fetchOnlineRadio(
                baseSong = song,
                limit = 16,
                sessionHistory = sessionHistory,
                userProfile = if (personalizationEnabled) userProfile else null
            )
            if (fetched.isNotEmpty()) {
                onlineRadioSongs = if (dismissedRecIds.isEmpty()) fetched else fetched.filterNot { it.id in dismissedRecIds }
            }
        } catch (e: Exception) {
            android.util.Log.w("NowPlayingRadio", "Failed to fetch online radio: ${e.message}")
        } finally {
            isLoadingRecommendations = false
        }
    }

    val volumeController = remember(context) { VolumeController(context) }
    var currentVolume by remember { mutableIntStateOf(volumeController.currentVolume) }
    val maxVolume = remember { volumeController.maxVolume }
    var showVolumeOverlay by remember { mutableStateOf(false) }
    var volumeHideTrigger by remember { mutableIntStateOf(0) }

    var liveSkipHint by remember { mutableStateOf<SkipDirection?>(null) }
    var activeSkipFeedback by remember { mutableStateOf<SkipDirection?>(null) }
    var skipHideTrigger by remember { mutableIntStateOf(0) }

    var horizontalVinylOffset by remember { mutableFloatStateOf(0f) }
    val animatedVinylOffsetX by animateFloatAsState(
        targetValue = horizontalVinylOffset,
        animationSpec = spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
        ),
        label = "vinyl_offset_x"
    )

    LaunchedEffect(volumeHideTrigger) {
        if (volumeHideTrigger > 0) {
            showVolumeOverlay = true
            delay(1250)
            showVolumeOverlay = false
        }
    }

    LaunchedEffect(skipHideTrigger) {
        if (skipHideTrigger > 0) {
            delay(1100)
            activeSkipFeedback = null
        }
    }

    val handleSkipNext: () -> Unit = {
        activeSkipFeedback = SkipDirection.NEXT
        skipHideTrigger++
        onNextClick()
    }

    val handleSkipPrevious: () -> Unit = {
        activeSkipFeedback = SkipDirection.PREVIOUS
        skipHideTrigger++
        onPreviousClick()
    }

    val handleVolumeAdjust: (Int, Int) -> Unit = { step, _ ->
        val newVol = volumeController.changeVolumeBy(step)
        currentVolume = newVol
        volumeHideTrigger++
    }

    val rotationAnim = remember(song.id) { Animatable(0f) }
    LaunchedEffect(isPlaying, song.id) {
        while (isPlaying) {
            rotationAnim.animateTo(
                targetValue = rotationAnim.value + 360f,
                animationSpec = tween(durationMillis = 12000, easing = LinearEasing)
            )
        }
    }

    val artworkPalette = com.example.ui.components.rememberArtworkPalette(song)

    var syncedPreviewLines by remember(song.id) { mutableStateOf<List<SynchronizedLyricLine>>(emptyList()) }
    var lyricsSourceTag by remember(song.id) { mutableStateOf("Live Synced") }
    var isLyricsLoading by remember(song.id) { mutableStateOf(true) }

    LaunchedEffect(song.id, lyricsRefreshKey) {
        isLyricsLoading = true
        val result = LyricsService.fetchSynchronizedLyrics(
            title = song.title,
            artist = song.artist,
            durationMs = if (durationMs > 0) durationMs else song.durationMs,
            existingLyrics = song.lyrics
        )
        syncedPreviewLines = result.first
        lyricsSourceTag = result.second.ifBlank { "Live Synced" }
        isLyricsLoading = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060908))
    ) {
        // Subtle Ambient Blurred Art
        if (song.artworkUri.isNotBlank()) {
            AsyncImage(
                model = remember(song.artworkUri) {
                    ImageRequest.Builder(context)
                        .data(song.artworkUri)
                        .size(96, 96)
                        .crossfade(false)
                        .build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = if (isBatterySaverEngaged) 0.10f else 0.18f
                        scaleX = 1.25f
                        scaleY = 1.25f
                    }
            )
        }

        com.example.ui.components.DynamicAnimatedGradientBackground(
            palette = artworkPalette,
            isPlaying = isPlaying,
            modifier = Modifier.fillMaxSize()
        )

        // Luxury Obsidian-Emerald-Champagne Vignette (Matches Phone Screens 1, 2, 3)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF09120D).copy(alpha = 0.72f),
                            Color(0xFF101912).copy(alpha = 0.65f),
                            Color(0xFF0E130F).copy(alpha = 0.78f),
                            Color(0xFF070908).copy(alpha = 0.94f),
                            Color(0xFF040505).copy(alpha = 0.98f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            // ------------------------------------------------------------
            // SHARED TOP BAR (Screens 1, 2, and 3)
            // ------------------------------------------------------------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (subView != NowPlayingSubView.PLAYER) {
                            subView = NowPlayingSubView.PLAYER
                        } else {
                            onCollapse()
                        }
                    },
                    modifier = Modifier.testTag("now_playing_collapse")
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Collapse",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "PLAYING FROM",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color.White.copy(alpha = 0.65f),
                            letterSpacing = 1.2.sp,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    )
                    Text(
                        text = song.title.ifBlank { song.album.ifEmpty { "Swarix Music" } },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 14.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val isTimerActive = sleepTimerSecondsRemaining > 0
                    Surface(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showSleepTimer = true }
                            .testTag("btn_quick_sleep_timer"),
                        color = if (isTimerActive) ChampagneGold.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.10f),
                        border = BorderStroke(
                            1.dp,
                            if (isTimerActive) ChampagneGold.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f)
                        ),
                        shape = CircleShape
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (isTimerActive) 9.dp else 8.dp,
                                vertical = 7.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = "Sleep Timer",
                                tint = if (isTimerActive) ChampagneGold else Color.White.copy(alpha = 0.90f),
                                modifier = Modifier.size(16.dp)
                            )
                            if (isTimerActive) {
                                val mins = (sleepTimerSecondsRemaining + 59) / 60
                                Text(
                                    text = "${mins}m",
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = ChampagneGold,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }
                    }

                    Box {
                        IconButton(onClick = { showMenu = !showMenu }) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Options",
                                tint = Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Smart Shuffle (Swarix AI)") },
                                leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = colors.primaryAccent) },
                                onClick = {
                                    showMenu = false
                                    onSmartShuffle?.invoke()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (bassHapticsEnabled) "Bass Mode: ON" else "Bass Mode: OFF") },
                                leadingIcon = { Icon(Icons.Default.Vibration, contentDescription = null, tint = if (bassHapticsEnabled) colors.primaryAccent else colors.mutedText) },
                                onClick = {
                                    showMenu = false
                                    onToggleBassHaptics?.invoke()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("8K Float Audio Specs") },
                                leadingIcon = { Icon(Icons.Default.HighQuality, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    showQualitySpecs = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Sleep Timer") },
                                leadingIcon = { Icon(Icons.Default.Bedtime, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    showSleepTimer = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Manage Full Queue") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onOpenQueue()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Full Karaoke Lyrics & AI Translate") },
                                leadingIcon = { Icon(Icons.Default.Subtitles, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onOpenLyrics()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Open Studio Equalizer") },
                                leadingIcon = { Icon(Icons.Default.Equalizer, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onOpenEqualizer()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Share Track") },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    val sendIntent = Intent().apply {
                                        action = Intent.ACTION_SEND
                                        putExtra(Intent.EXTRA_TEXT, "Listening to ${song.title} by ${song.artist} on Swarix!")
                                        type = "text/plain"
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, "Share Track"))
                                }
                            )
                        }
                    }
                }
            }

            // ------------------------------------------------------------
            // ANIMATED SUB-VIEW SWITCHER (Screen 1 Player | Screen 2 Queue | Screen 3 Lyrics)
            // ------------------------------------------------------------
            AnimatedContent(
                targetState = subView,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                modifier = Modifier.weight(1f),
                label = "now_playing_subview"
            ) { currentSubView ->
                when (currentSubView) {
                    NowPlayingSubView.PLAYER -> {
                        val listState = rememberLazyListState()
                        val isCached = isSongCached || song.isLocal || song.contentUri.startsWith("content://") || song.contentUri.startsWith("file://")
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item(key = "main_mobile_stage") {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Spacer(modifier = Modifier.height(6.dp))

                                    // Rounded Square Album Artwork with Subtle Peeking Spinning Vinyl Record (Screen 1)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(264.dp)
                                            .playerSwipeGestures(
                                                onSkipNext = handleSkipNext,
                                                onSkipPrevious = handleSkipPrevious,
                                                onVolumeAdjust = handleVolumeAdjust,
                                                onHorizontalDragOffset = { horizontalVinylOffset = it },
                                                onSkipDirectionHint = { liveSkipHint = it }
                                            )
                                            .testTag("now_playing_gesture_area"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        // Peeking Spinning Vinyl behind right edge of cover
                                        Box(
                                            modifier = Modifier
                                                .offset { IntOffset((48.dp.toPx() + animatedVinylOffsetX * 0.6f).toInt(), 0) }
                                                .size(214.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.radialGradient(
                                                        listOf(
                                                            Color(0xFF1A1916),
                                                            Color(0xFF0A0A09),
                                                            Color(0xFF201C14),
                                                            Color(0xFF070706)
                                                        )
                                                    )
                                                )
                                                .border(1.dp, ChampagneGold.copy(alpha = 0.25f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Canvas(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer { rotationZ = rotationAnim.value }
                                            ) {
                                                val center = Offset(size.width / 2f, size.height / 2f)
                                                val maxR = size.minDimension / 2f
                                                listOf(0.95f, 0.87f, 0.79f, 0.71f, 0.63f, 0.55f).forEach { factor ->
                                                    drawCircle(
                                                        color = Color(0xFF3E3524).copy(alpha = 0.55f),
                                                        radius = maxR * factor,
                                                        center = center,
                                                        style = Stroke(width = 1.dp.toPx())
                                                    )
                                                }
                                                // Specular gold reflection arc
                                                drawArc(
                                                    color = ChampagneGold.copy(alpha = 0.30f),
                                                    startAngle = -35f,
                                                    sweepAngle = 70f,
                                                    useCenter = false,
                                                    style = Stroke(width = 3.dp.toPx())
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(64.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF14120E))
                                                    .border(1.dp, ChampagneGold.copy(alpha = 0.4f), CircleShape)
                                            )
                                        }

                                        // Foreground Rounded Square Album Art with Soft Champagne-Gold Border
                                        Box(
                                            modifier = Modifier
                                                .offset { IntOffset((-12.dp.toPx() + animatedVinylOffsetX).toInt(), 0) }
                                                .size(246.dp)
                                                .shadow(
                                                    elevation = 24.dp,
                                                    shape = RoundedCornerShape(24.dp),
                                                    ambientColor = ChampagneGold.copy(alpha = 0.22f),
                                                    spotColor = ChampagneGold.copy(alpha = 0.26f)
                                                )
                                                .clip(RoundedCornerShape(24.dp))
                                                .background(Color(0xFF141615))
                                                .border(
                                                    width = 1.2.dp,
                                                    brush = Brush.linearGradient(
                                                        listOf(
                                                            ChampagneGold.copy(alpha = 0.55f),
                                                            Color.White.copy(alpha = 0.16f),
                                                            ChampagneGold.copy(alpha = 0.40f)
                                                        )
                                                    ),
                                                    shape = RoundedCornerShape(24.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (song.artworkUri.isNotEmpty()) {
                                                AsyncImage(
                                                    model = song.artworkUri,
                                                    contentDescription = song.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(ChampagneGold),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    com.example.ui.components.SwarixLogoMark(
                                                        size = 84.dp,
                                                        tint = Color(0xFF0E100E),
                                                        enableGlow = false
                                                    )
                                                }
                                            }
                                        }

                                        if (liveSkipHint != null && activeSkipFeedback == null) {
                                            TrackSkipFeedbackOverlay(
                                                visible = true,
                                                direction = liveSkipHint,
                                                modifier = Modifier.align(Alignment.Center)
                                            )
                                        }

                                        TrackSkipFeedbackOverlay(
                                            visible = activeSkipFeedback != null,
                                            direction = activeSkipFeedback,
                                            modifier = Modifier.align(Alignment.Center)
                                        )

                                        VolumeFeedbackOverlay(
                                            visible = showVolumeOverlay,
                                            currentVolume = currentVolume,
                                            maxVolume = maxVolume,
                                            modifier = Modifier.align(Alignment.Center)
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    // Song Title + Artist + Green Checkmark + Heart Row
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = song.title,
                                                style = MaterialTheme.typography.headlineSmall.copy(
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color.White,
                                                    fontSize = 23.sp
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = song.artist,
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    color = Color.White.copy(alpha = 0.70f),
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 14.sp
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            IconButton(
                                                onClick = { onToggleDownload?.invoke(song) },
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .testTag("btn_download_offline")
                                            ) {
                                                Icon(
                                                    imageVector = if (isCached) Icons.Default.CheckCircle else Icons.Default.Download,
                                                    contentDescription = if (isCached) "Saved Offline" else "Download Offline",
                                                    tint = if (isCached) EmeraldBright else EmeraldBright.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(23.dp)
                                                )
                                            }

                                            IconButton(
                                                onClick = { onFavoriteToggle(song) },
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .testTag("btn_favorite")
                                            ) {
                                                Icon(
                                                    imageVector = if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                    contentDescription = "Favorite",
                                                    tint = if (song.isFavorite) ChampagneGold else Color.White.copy(alpha = 0.82f),
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                    }

                                    // 3 Compact Audio Telemetry Pills (8K ULTRA | DSP | BASS)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier
                                                .wrapContentWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable { showQualitySpecs = true }
                                                .testTag("4k_quality_badge"),
                                            color = Color(0xFF0E291A),
                                            border = BorderStroke(1.dp, EmeraldBright.copy(alpha = 0.55f)),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.HighQuality,
                                                    contentDescription = null,
                                                    tint = EmeraldBright,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = "8K ULTRA",
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = EmeraldBright,
                                                        letterSpacing = 0.6.sp
                                                    )
                                                )
                                            }
                                        }

                                        Surface(
                                            modifier = Modifier
                                                .wrapContentWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable { onToggleDsp() }
                                                .testTag("dsp_sound_pill"),
                                            color = if (isDspEnabled) AquaTeal.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isDspEnabled) AquaTeal else Color.White.copy(alpha = 0.20f)
                                            ),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.GraphicEq,
                                                    contentDescription = "DSP Equalizer",
                                                    tint = if (isDspEnabled) AquaTeal else Color.White.copy(alpha = 0.65f),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = if (isDspEnabled) "DSP ON" else "DSP OFF",
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isDspEnabled) AquaTeal else Color.White.copy(alpha = 0.72f),
                                                        letterSpacing = 0.6.sp
                                                    )
                                                )
                                            }
                                        }

                                        Surface(
                                            modifier = Modifier
                                                .wrapContentWidth()
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable { onToggleBassHaptics?.invoke() }
                                                .testTag("tactile_bass_badge"),
                                            color = if (bassHapticsEnabled) ChampagneGold.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (bassHapticsEnabled) ChampagneGold else Color.White.copy(alpha = 0.20f)
                                            ),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Equalizer,
                                                    contentDescription = "Bass Mode",
                                                    tint = if (bassHapticsEnabled) ChampagneGold else Color.White.copy(alpha = 0.65f),
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Text(
                                                    text = if (bassHapticsEnabled) "BASS ON" else "BASS OFF",
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (bassHapticsEnabled) ChampagneGold else Color.White.copy(alpha = 0.72f),
                                                        letterSpacing = 0.6.sp
                                                    )
                                                )
                                            }
                                        }
                                    }

                                    // Symmetrical Golden Spectrum Waveform
                                    VisualWaveformComponent(
                                        isPlaying = isPlaying,
                                        bassHapticsEnabled = bassHapticsEnabled,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .padding(vertical = 2.dp)
                                            .testTag("visual_waveform_component")
                                    )

                                    // Glowing Champagne-Gold Progress Slider
                                    NowPlayingProgressSection(
                                        progressFlow = progressFlow,
                                        fallbackProgressMs = progressMs,
                                        durationMs = durationMs,
                                        songDurationMs = song.durationMs,
                                        accentColor = ChampagneGold,
                                        onSeek = onSeek
                                    )

                                    // 5-Button Transport Controls with Signature Gold Ring Play/Pause
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = onShuffleToggle,
                                            modifier = Modifier.testTag("btn_shuffle")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Shuffle,
                                                contentDescription = "Shuffle",
                                                tint = if (isShuffle) ChampagneGold else Color.White.copy(alpha = 0.60f),
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = onPreviousClick,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("btn_prev")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SkipPrevious,
                                                contentDescription = "Previous",
                                                tint = Color.White,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }

                                        // Signature Champagne Gold Ring Play/Pause Button
                                        Box(
                                            modifier = Modifier
                                                .size(68.dp)
                                                .shadow(
                                                    elevation = 16.dp,
                                                    shape = CircleShape,
                                                    ambientColor = ChampagneGold.copy(alpha = 0.55f),
                                                    spotColor = ChampagneGold.copy(alpha = 0.65f)
                                                )
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.radialGradient(
                                                        listOf(
                                                            ChampagneGold.copy(alpha = 0.34f),
                                                            Color(0xFF2B2416).copy(alpha = 0.85f)
                                                        )
                                                    )
                                                )
                                                .border(2.2.dp, ChampagneGold, CircleShape)
                                                .bouncyClick(onClick = onPlayPauseClick)
                                                .testTag("btn_play_pause"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = if (isPlaying) "Pause" else "Play",
                                                tint = Color(0xFFFFF4D6),
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = onNextClick,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("btn_next")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SkipNext,
                                                contentDescription = "Next",
                                                tint = Color.White,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = onRepeatToggle,
                                            modifier = Modifier.testTag("btn_repeat")
                                        ) {
                                            Icon(
                                                imageVector = when (repeatMode) {
                                                    RepeatMode.ONE -> Icons.Default.RepeatOne
                                                    RepeatMode.ALL -> Icons.Default.Repeat
                                                    RepeatMode.OFF -> Icons.Default.Repeat
                                                },
                                                contentDescription = "Repeat",
                                                tint = if (repeatMode != RepeatMode.OFF) ChampagneGold else Color.White.copy(alpha = 0.60f),
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }

                                    // Bottom 5-Item Labeled Dock matching Image 2 (Queue | EQ | Lyrics | Share | Device)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp, bottom = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        DockActionItem(
                                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                                            label = "Queue",
                                            isActive = false,
                                            onClick = { subView = NowPlayingSubView.UP_NEXT },
                                            modifier = Modifier.testTag("btn_queue")
                                        )
                                        DockActionItem(
                                            icon = Icons.Default.Tune,
                                            label = "EQ",
                                            isActive = true,
                                            onClick = onOpenEqualizer,
                                            modifier = Modifier.testTag("btn_equalizer")
                                        )
                                        DockActionItem(
                                            icon = Icons.Default.Subtitles,
                                            label = "Lyrics",
                                            isActive = false,
                                            onClick = { subView = NowPlayingSubView.LYRICS },
                                            modifier = Modifier.testTag("btn_lyrics")
                                        )
                                        DockActionItem(
                                            icon = Icons.Default.Share,
                                            label = "Share",
                                            isActive = false,
                                            onClick = { com.example.core.share.ShareHelper.shareTrack(context, song) },
                                            modifier = Modifier.testTag("btn_share_track")
                                        )
                                        DockActionItem(
                                            icon = Icons.Default.Devices,
                                            label = "Device",
                                            isActive = currentDeviceId != "phone",
                                            onClick = { showDevicePicker = true },
                                            modifier = Modifier.testTag("btn_connect_device")
                                        )
                                    }
                                }
                            }

                            // Scrollable Studio Extras Below the Fold (Preserves Soundstage Carousel & Smart Radio)
                            item(key = "soundstage_engine") {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp)),
                                    color = Color(0xFF141517).copy(alpha = 0.85f),
                                    border = BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.22f))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Speed,
                                                    contentDescription = null,
                                                    tint = ChampagneGold,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "Studio Soundstage",
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = Color.White,
                                                        fontSize = 13.sp
                                                    )
                                                )
                                            }
                                            Text(
                                                text = "8K FLOAT DSP",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = EmeraldBright,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 10.sp
                                                )
                                            )
                                        }

                                        val soundstageModes = listOf(
                                            "128 kbps Data Saver" to "Low bandwidth • Zero latency",
                                            "320 kbps Studio HQ" to "Balanced studio bitstream",
                                            "24-bit 96kHz Lossless" to "Hi-Res Master • Studio dynamic range",
                                            "Dolby Atmos 3D Spatial" to "360° Object-based binaural soundstage",
                                            "Concert Live Arena DSP" to "Expansive reverberant stadium acoustic",
                                            "8K Ultra Studio DSP" to "Surround spatial immersion",
                                            "Direct DAC Pure Bypass" to "Unprocessed bit-perfect path"
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            soundstageModes.forEach { (mode, subtitle) ->
                                                val isSelected = testQualityMode == mode || (testQualityMode.startsWith("24-bit") && mode.startsWith("24-bit"))
                                                Surface(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable {
                                                            testQualityMode = mode
                                                            onSoundstageModeSelected?.invoke(mode)
                                                        }
                                                        .testTag("soundstage_mode_${mode.take(6).lowercase()}"),
                                                    color = if (isSelected) ChampagneGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f),
                                                    border = BorderStroke(
                                                        1.2.dp,
                                                        if (isSelected) ChampagneGold else Color.White.copy(alpha = 0.15f)
                                                    ),
                                                    shape = RoundedCornerShape(12.dp)
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Text(
                                                            text = mode,
                                                            style = MaterialTheme.typography.labelMedium.copy(
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (isSelected) ChampagneGold else Color.White,
                                                                fontSize = 12.sp
                                                            )
                                                        )
                                                        Text(
                                                            text = subtitle,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                color = Color.White.copy(alpha = 0.60f),
                                                                fontSize = 10.sp
                                                            )
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        ElevatedButton(
                                            onClick = {
                                                onSoundstageModeSelected?.invoke(testQualityMode)
                                                isTestingAudio = true
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = ButtonDefaults.elevatedButtonColors(
                                                containerColor = if (isTestingAudio) EmeraldBright.copy(alpha = 0.30f) else Color(0xFF222623),
                                                contentColor = Color.White
                                            ),
                                            border = BorderStroke(1.dp, if (isTestingAudio) EmeraldBright else ChampagneGold.copy(alpha = 0.30f))
                                        ) {
                                            Icon(
                                                imageVector = if (isTestingAudio) Icons.Default.Check else Icons.Default.Speed,
                                                contentDescription = null,
                                                tint = if (isTestingAudio) EmeraldBright else ChampagneGold,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isTestingAudio) "Soundstage Engaged: $testQualityMode Active" else "Engage Studio Soundstage",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    fontSize = 12.sp
                                                )
                                            )
                                        }
                                        if (isTestingAudio) {
                                            LaunchedEffect(Unit) {
                                                delay(2800)
                                                isTestingAudio = false
                                            }
                                            Text(
                                                text = "✓ 8K Float Pipeline Active: 32-bit PCM • Zero-Clipping Limiter • Smooth Bluetooth A2DP.",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = EmeraldBright,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            item { Spacer(modifier = Modifier.height(16.dp)) }
                        }
                    }

                    // ------------------------------------------------------------
                    // SCREEN 2: UP NEXT / SONG RADIO / MORE LIKE THIS QUEUE VIEW
                    // ------------------------------------------------------------
                    NowPlayingSubView.UP_NEXT,
                    NowPlayingSubView.SONG_RADIO,
                    NowPlayingSubView.MORE_LIKE_THIS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp)
                        ) {
                            Spacer(modifier = Modifier.height(4.dp))

                            // 3 Gold Segmented Tabs (Screen 2)
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = Color.White.copy(alpha = 0.06f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    SegmentedPillTab(
                                        text = "Up Next",
                                        selected = currentSubView == NowPlayingSubView.UP_NEXT,
                                        onClick = { subView = NowPlayingSubView.UP_NEXT },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SegmentedPillTab(
                                        text = "Song Radio",
                                        selected = currentSubView == NowPlayingSubView.SONG_RADIO,
                                        onClick = { subView = NowPlayingSubView.SONG_RADIO },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SegmentedPillTab(
                                        text = "More Like This",
                                        selected = currentSubView == NowPlayingSubView.MORE_LIKE_THIS,
                                        onClick = { subView = NowPlayingSubView.MORE_LIKE_THIS },
                                        modifier = Modifier.weight(1.1f)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // Section Title + Smart Match Switch
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when (currentSubView) {
                                        NowPlayingSubView.UP_NEXT -> "Up Next"
                                        NowPlayingSubView.SONG_RADIO -> "Song Radio"
                                        else -> "More Like This"
                                    },
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp
                                    )
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (currentSubView != NowPlayingSubView.UP_NEXT) {
                                        IconButton(
                                            onClick = { recRefreshTrigger++ },
                                            modifier = Modifier.size(28.dp).testTag("btn_refresh_recommendations")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = "Refresh",
                                                tint = ChampagneGold,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Smart Match",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            color = ChampagneGold,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                    )
                                    Switch(
                                        checked = smartAutoplayEnabled,
                                        onCheckedChange = { enabled ->
                                            onToggleSmartAutoplay?.invoke(enabled)
                                            if (enabled) onSmartShuffle?.invoke()
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = ChampagneGold,
                                            uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                                            uncheckedTrackColor = Color.White.copy(alpha = 0.18f)
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            val tracksToShow: List<Pair<Int, Song>> = remember(
                                currentSubView, queue, queueIndex, displayRecommendations
                            ) {
                                when (currentSubView) {
                                    NowPlayingSubView.UP_NEXT -> {
                                        val upcoming = queue.mapIndexedNotNull { idx, item ->
                                            if (idx > queueIndex) idx to item else null
                                        }
                                        if (upcoming.isNotEmpty()) upcoming
                                        else displayRecommendations.mapIndexed { idx, s -> -(idx + 1) to s }
                                    }
                                    else -> displayRecommendations.mapIndexed { idx, s -> -(idx + 1) to s }
                                }
                            }

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (isLoadingRecommendations && tracksToShow.isEmpty()) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(120.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(color = ChampagneGold)
                                        }
                                    }
                                } else {
                                    itemsIndexed(tracksToShow, key = { pos, pair -> "${pair.first}_${pair.second.id}_$pos" }) { _, (queueIdx, track) ->
                                        val matchPct = remember(track.id, song.id) {
                                            val sVec = SpotifyTwoTowerModel.encodeItemEmbedding(song)
                                            val rVec = SpotifyTwoTowerModel.encodeItemEmbedding(track)
                                            (SpotifyTwoTowerModel.cosineDot(sVec, rVec) * 100.0).toInt().coerceIn(82, 99)
                                        }
                                        val subTag = listOfNotNull(
                                            track.mood.takeIf { it.isNotBlank() },
                                            track.language.takeIf { it.isNotBlank() && it != track.mood }
                                        ).firstOrNull() ?: "Match"

                                        var rowMenuOpen by remember { mutableStateOf(false) }

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    if (queueIdx < 0) {
                                                        onRecommendationClicked?.invoke(song.id, track, effectiveFilter.name)
                                                    }
                                                    onSongSelected?.invoke(track)
                                                }
                                                .padding(vertical = 8.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(50.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF171B17)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (track.artworkUri.isNotEmpty()) {
                                                    AsyncImage(
                                                        model = track.artworkUri,
                                                        contentDescription = track.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.MusicNote,
                                                        contentDescription = null,
                                                        tint = ChampagneGold
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = track.title,
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        color = Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 15.sp
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "${track.artist} • $subTag • ${matchPct}%",
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        color = Color.White.copy(alpha = 0.65f),
                                                        fontSize = 12.sp
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Box {
                                                IconButton(
                                                    onClick = { rowMenuOpen = true },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.MoreVert,
                                                        contentDescription = "Track options",
                                                        tint = Color.White.copy(alpha = 0.72f),
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                DropdownMenu(
                                                    expanded = rowMenuOpen,
                                                    onDismissRequest = { rowMenuOpen = false }
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text("Play Now") },
                                                        onClick = {
                                                            rowMenuOpen = false
                                                            onSongSelected?.invoke(track)
                                                        }
                                                    )
                                                    if (queueIdx >= 0 && onRemoveFromQueue != null) {
                                                        DropdownMenuItem(
                                                            text = { Text("Remove from Queue") },
                                                            onClick = {
                                                                rowMenuOpen = false
                                                                onRemoveFromQueue(queueIdx)
                                                            }
                                                        )
                                                    } else if (onDislikeSong != null) {
                                                        DropdownMenuItem(
                                                            text = { Text("Not Interested") },
                                                            onClick = {
                                                                rowMenuOpen = false
                                                                dismissedRecIds = dismissedRecIds + track.id
                                                                onDislikeSong(track)
                                                            }
                                                        )
                                                    }
                                                    DropdownMenuItem(
                                                        text = { Text("Open Full Queue Editor") },
                                                        onClick = {
                                                            rowMenuOpen = false
                                                            onOpenQueue()
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Floating Obsidian-Gold Mini Player Pill (returns to Screen 1)
                            FloatingGoldMiniPlayerBar(
                                song = song,
                                isPlaying = isPlaying,
                                progressFlow = progressFlow,
                                fallbackProgressMs = progressMs,
                                durationMs = durationMs,
                                onPlayPauseClick = onPlayPauseClick,
                                onReturnToPlayer = { subView = NowPlayingSubView.PLAYER }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }

                    // ------------------------------------------------------------
                    // SCREEN 3: LIVE SYNCED LYRICS VIEW
                    // ------------------------------------------------------------
                    NowPlayingSubView.LYRICS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp)
                        ) {
                            Spacer(modifier = Modifier.height(4.dp))

                            // 3 Gold Segmented Tabs (Screen 3: Up Next | Song Radio | [Lyrics])
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = Color.White.copy(alpha = 0.06f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    SegmentedPillTab(
                                        text = "Up Next",
                                        selected = false,
                                        onClick = { subView = NowPlayingSubView.UP_NEXT },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SegmentedPillTab(
                                        text = "Song Radio",
                                        selected = false,
                                        onClick = { subView = NowPlayingSubView.SONG_RADIO },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SegmentedPillTab(
                                        text = "Lyrics",
                                        selected = true,
                                        onClick = { },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Synced Lyrics List Area
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            ) {
                                if (isLyricsLoading && syncedPreviewLines.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = ChampagneGold)
                                    }
                                } else {
                                    InlineSyncedLyricsList(
                                        songTitle = song.title,
                                        syncedLines = syncedPreviewLines,
                                        progressFlow = progressFlow,
                                        fallbackProgressMs = progressMs,
                                        fontScale = lyricsFontScale,
                                        onSeek = onSeek
                                    )
                                }
                            }

                            // Bottom Lyrics Action Strip (A^A | ● Live Synced | Fullscreen)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        lyricsFontScale = when {
                                            lyricsFontScale < 1.0f -> 1.05f
                                            lyricsFontScale < 1.2f -> 1.22f
                                            else -> 0.88f
                                        }
                                    }
                                ) {
                                    Text(
                                        text = "A\u1d2c",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 18.sp
                                        )
                                    )
                                }

                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { lyricsRefreshKey++ },
                                    shape = RoundedCornerShape(20.dp),
                                    color = Color(0xFF141814),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(EmeraldBright)
                                        )
                                        Text(
                                            text = if (syncedPreviewLines.isNotEmpty()) "Live Synced" else lyricsSourceTag,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                color = Color.White,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp
                                            )
                                        )
                                    }
                                }

                                IconButton(onClick = onOpenLyrics) {
                                    Icon(
                                        imageVector = Icons.Default.Fullscreen,
                                        contentDescription = "Full Karaoke Lyrics",
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            // Floating Obsidian-Gold Mini Player Pill (returns to Screen 1)
                            FloatingGoldMiniPlayerBar(
                                song = song,
                                isPlaying = isPlaying,
                                progressFlow = progressFlow,
                                fallbackProgressMs = progressMs,
                                durationMs = durationMs,
                                onPlayPauseClick = onPlayPauseClick,
                                onReturnToPlayer = { subView = NowPlayingSubView.PLAYER }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }
                }
            }
        }

        // Modals
        if (showDevicePicker) {
            AudioDevicePickerDialog(
                currentDeviceId = currentDeviceId,
                onSelectDevice = { device ->
                    currentDeviceId = device.id
                    showDevicePicker = false
                },
                onDismiss = { showDevicePicker = false }
            )
        }

        if (showSleepTimer) {
            SleepTimerDialog(
                currentMinutes = currentSleepMinutes,
                secondsRemaining = sleepTimerSecondsRemaining,
                isFadingOut = isSleepTimerFading,
                onSelectMinutes = { mins ->
                    currentSleepMinutes = mins
                },
                onSetSleepTimer = { mins, fadeSecs, isEnd ->
                    currentSleepMinutes = mins
                    onSetSleepTimer?.invoke(mins, fadeSecs, isEnd)
                },
                onCancelTimer = {
                    onCancelSleepTimer?.invoke()
                },
                onAddMinutes = { mins ->
                    onAddSleepTimerMinutes?.invoke(mins)
                },
                onDismiss = { showSleepTimer = false }
            )
        }

        if (showQualitySpecs) {
            AudioQualitySpecsDialog(
                onDismiss = { showQualitySpecs = false }
            )
        }

        if (showListenTogetherDialog) {
            com.example.ui.components.ListenTogetherDialog(
                currentTrackTitle = song.title,
                currentTrackArtist = song.artist,
                activeSessionId = activeListenSessionId,
                onSessionStarted = { sessionId ->
                    activeListenSessionId = sessionId
                },
                onSessionJoined = { sessionId ->
                    activeListenSessionId = sessionId
                },
                onSessionLeft = {
                    activeListenSessionId = null
                },
                onDismiss = { showListenTogetherDialog = false }
            )
        }
    }
}

@Composable
private fun DockActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .bouncyClick(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) ChampagneGold.copy(alpha = 0.16f) else Color.Transparent,
        border = if (isActive) BorderStroke(1.dp, ChampagneGold.copy(alpha = 0.45f)) else null
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) ChampagneGold else Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = if (isActive) ChampagneGold else Color.White.copy(alpha = 0.75f),
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.sp
                ),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun SegmentedPillTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = if (selected) ChampagneGold else Color.Transparent
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    color = if (selected) Color(0xFF14120D) else Color.White.copy(alpha = 0.85f),
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                    fontSize = 12.sp
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FloatingGoldMiniPlayerBar(
    song: Song,
    isPlaying: Boolean,
    progressFlow: StateFlow<Long>?,
    fallbackProgressMs: Long,
    durationMs: Long,
    onPlayPauseClick: () -> Unit,
    onReturnToPlayer: () -> Unit
) {
    val liveProgressMs = progressFlow?.collectAsStateWithLifecycle()?.value ?: fallbackProgressMs
    val totalMs = if (durationMs > 0) durationMs else song.durationMs.coerceAtLeast(1L)
    val ratio = (liveProgressMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onReturnToPlayer),
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF141714).copy(alpha = 0.94f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    ChampagneGold.copy(alpha = 0.55f),
                    Color.White.copy(alpha = 0.16f),
                    ChampagneGold.copy(alpha = 0.50f)
                )
            )
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1F231E)),
                    contentAlignment = Alignment.Center
                ) {
                    if (song.artworkUri.isNotEmpty()) {
                        AsyncImage(
                            model = song.artworkUri,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = ChampagneGold
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 12.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(ChampagneGold.copy(alpha = 0.18f))
                        .border(1.8.dp, ChampagneGold, CircleShape)
                        .bouncyClick(onClick = onPlayPauseClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = ChampagneGold,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Bottom Thin Champagne Gold Progress Indicator
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(Color.White.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio)
                        .height(2.5.dp)
                        .background(ChampagneGold)
                )
            }
        }
    }
}

@Composable
private fun InlineSyncedLyricsList(
    songTitle: String,
    syncedLines: List<SynchronizedLyricLine>,
    progressFlow: StateFlow<Long>?,
    fallbackProgressMs: Long,
    fontScale: Float,
    onSeek: (Long) -> Unit
) {
    val liveProgressMs = progressFlow?.collectAsStateWithLifecycle()?.value ?: fallbackProgressMs
    val listState = rememberLazyListState()

    val activeIdx = remember(liveProgressMs, syncedLines) {
        if (syncedLines.isEmpty()) -1
        else {
            var idx = -1
            for (i in syncedLines.indices) {
                if (liveProgressMs >= syncedLines[i].timeMs) idx = i else break
            }
            if (idx < 0) 0 else idx
        }
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx in syncedLines.indices && !listState.isScrollInProgress) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "inline_lyric_bars")
    val barPulse by pulseTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = AnimRepeatMode.Reverse
        ),
        label = "bar_pulse"
    )

    if (syncedLines.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Lyrics for \"$songTitle\" are syncing...",
                style = MaterialTheme.typography.titleMedium.copy(
                    color = ChampagneGold,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            itemsIndexed(syncedLines) { index, line ->
                val isCurrent = index == activeIdx
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSeek(line.timeMs) }
                        .padding(vertical = 4.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isCurrent) {
                        // Animated Golden Mini Waveform Bars beside Active Lyric Line (Screen 3)
                        Row(
                            modifier = Modifier.padding(end = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(0.55f, 1.0f, 0.72f, 0.45f).forEachIndexed { bIdx, h ->
                                val modH = (12 + (14 * h * if (bIdx % 2 == 0) barPulse else (1.35f - barPulse))).dp
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(modH)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(ChampagneGold)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(30.dp)
                                .padding(end = 0.dp)
                                .background(ChampagneGold.copy(alpha = 0.40f))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }

                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            color = if (isCurrent) Color(0xFFFFF7E3) else Color.White.copy(alpha = 0.42f),
                            fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Medium,
                            fontSize = ((if (isCurrent) 24f else 19f) * fontScale).sp,
                            lineHeight = ((if (isCurrent) 31f else 25f) * fontScale).sp
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlayingProgressSection(
    progressFlow: StateFlow<Long>?,
    fallbackProgressMs: Long,
    durationMs: Long,
    songDurationMs: Long,
    accentColor: Color,
    onSeek: (Long) -> Unit
) {
    val liveProgressMs = progressFlow?.collectAsStateWithLifecycle()?.value ?: fallbackProgressMs
    var isSeeking by remember { mutableStateOf(false) }
    var seekPosition by remember { mutableFloatStateOf(0f) }

    val currentMs = if (isSeeking) seekPosition.toLong() else liveProgressMs
    val totalMs = if (durationMs > 0) durationMs else songDurationMs.coerceAtLeast(1L)
    val sliderValue = (currentMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = sliderValue,
            onValueChange = {
                isSeeking = true
                seekPosition = it * totalMs
            },
            onValueChangeFinished = {
                onSeek(seekPosition.toLong())
                isSeeking = false
            },
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("now_playing_slider")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatPlaybackTime(currentMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Color.White.copy(alpha = 0.72f),
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp
                )
            )
            Text(
                text = formatPlaybackTime(totalMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Color.White.copy(alpha = 0.72f),
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp
                )
            )
        }
    }
}

private fun formatPlaybackTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}
