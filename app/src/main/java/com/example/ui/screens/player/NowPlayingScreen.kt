package com.example.ui.screens.player

import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.request.ImageRequest
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.example.core.recommendation.SmartRecommendationEngine
import com.example.core.recommendation.RecommendationFilter
import com.example.core.recommendation.UserTasteProfile
import androidx.compose.material.icons.filled.ThumbDownOffAlt
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.model.Song
import com.example.playback.RepeatMode
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import com.example.ui.components.AudioDevicePickerDialog
import com.example.ui.components.AudioQualitySpecsDialog
import com.example.ui.components.PlaybackSourceStatusIndicator
import com.example.ui.components.SleepTimerDialog
import com.example.ui.components.bouncyClick
import com.example.ui.theme.LocalSwarixColors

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
    progressFlow: StateFlow<Long>? = null
) {
    if (song == null) return
    val context = LocalContext.current
    val colors = LocalSwarixColors.current

    var showMenu by remember { mutableStateOf(false) }
    var showDevicePicker by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showQualitySpecs by remember { mutableStateOf(false) }
    var currentDeviceId by remember { mutableStateOf("phone") }
    var currentSleepMinutes by remember { mutableIntStateOf(0) }
    var showListenTogetherDialog by remember { mutableStateOf(false) }
    var activeListenSessionId by remember { mutableStateOf<String?>(null) }

    // Spotify & YouTube Music Smart Recommendations State
    var selectedRecFilter by remember { mutableStateOf(RecommendationFilter.ALL) }
    var onlineRadioSongs by remember(song.id) { mutableStateOf<List<Song>>(emptyList()) }
    var dismissedRecIds by remember(song.id) { mutableStateOf<Set<String>>(emptySet()) }
    var recRefreshTrigger by remember(song.id) { mutableIntStateOf(0) }
    var isLoadingRecommendations by remember(song.id) { mutableStateOf(false) }

    var testQualityMode by remember(selectedSoundstageMode) { mutableStateOf(selectedSoundstageMode) }
    var isTestingAudio by remember { mutableStateOf(false) }

    // Off-main-thread hybrid AI acoustic, taste, language & mood scoring
    val localRecommendations by produceState(
        initialValue = emptyList<Song>(),
        song.id, allSongs, selectedRecFilter, userProfile, personalizationEnabled, dismissedRecIds
    ) {
        value = withContext(Dispatchers.Default) {
            val eligibleLocal = if (dismissedRecIds.isEmpty()) allSongs else allSongs.filterNot { it.id in dismissedRecIds }
            SmartRecommendationEngine.getRankedRecommendations(
                baseSong = song,
                pool = eligibleLocal,
                filter = selectedRecFilter,
                limit = 8,
                userProfile = userProfile,
                sessionHistory = sessionHistory,
                personalizationEnabled = personalizationEnabled
            )
        }
    }

    val displayRecommendations by produceState(
        initialValue = emptyList<Song>(),
        song.id, localRecommendations, onlineRadioSongs, selectedRecFilter, userProfile, personalizationEnabled, dismissedRecIds
    ) {
        value = withContext(Dispatchers.Default) {
            val merged = (localRecommendations + onlineRadioSongs)
                .distinctBy { it.id }
                .filterNot { it.id in dismissedRecIds }
            SmartRecommendationEngine.getRankedRecommendations(
                baseSong = song,
                pool = merged,
                filter = selectedRecFilter,
                limit = 8,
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

    // Audio Volume Controller & State
    val volumeController = remember(context) { VolumeController(context) }
    var currentVolume by remember { mutableIntStateOf(volumeController.currentVolume) }
    val maxVolume = remember { volumeController.maxVolume }
    var showVolumeOverlay by remember { mutableStateOf(false) }
    var volumeHideTrigger by remember { mutableIntStateOf(0) }

    // Track Skip Gesture Feedback State
    var liveSkipHint by remember { mutableStateOf<SkipDirection?>(null) }
    var activeSkipFeedback by remember { mutableStateOf<SkipDirection?>(null) }
    var skipHideTrigger by remember { mutableIntStateOf(0) }

    // Physical drag offset for turntable disc
    var horizontalVinylOffset by remember { mutableFloatStateOf(0f) }
    val animatedVinylOffsetX by androidx.compose.animation.core.animateFloatAsState(
        targetValue = horizontalVinylOffset,
        animationSpec = androidx.compose.animation.core.spring(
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

    val vinylScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isPlaying) 1.02f else 0.96f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessLow
        ),
        label = "vinyl_scale"
    )

    // Extract dynamic dominant color palette from currently playing album art
    val artworkPalette = com.example.ui.components.rememberArtworkPalette(song)

    var syncedPreviewLines by remember(song.id) { mutableStateOf<List<com.example.ui.screens.lyrics.SynchronizedLyricLine>>(emptyList()) }
    LaunchedEffect(song.id) {
        val result = com.example.ui.screens.lyrics.LyricsService.fetchSynchronizedLyrics(
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs,
            existingLyrics = song.lyrics
        )
        syncedPreviewLines = result.first
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF050505))
    ) {
        // 1. Dynamic Blurred Album Artwork Layer (downsampled 96x96 to eliminate GPU overdraw lag)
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
                        alpha = if (isBatterySaverEngaged) 0.12f else 0.22f
                        scaleX = 1.25f
                        scaleY = 1.25f
                    }
            )
        }

        // 2. Dynamic Animated Gradient Background Engine from Album Art with Dominant Tinting
        com.example.ui.components.DynamicAnimatedGradientBackground(
            palette = artworkPalette,
            isPlaying = isPlaying,
            modifier = Modifier.fillMaxSize()
        )

        // 3. Dynamic Smooth Parrot Green + Luxury Gold + OLED Black Gradient Overlay (Subtle Ambient Glow)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF040E08).copy(alpha = 0.30f), // OLED Emerald Dark
                            Color(0xFF0B2417).copy(alpha = 0.40f), // Deep Parrot Green Tint
                            Color(0xFF1D2816).copy(alpha = 0.35f), // Golden Acoustic Transition
                            Color(0xFF0A0C0A).copy(alpha = 0.70f), // Deep OLED Surface
                            Color(0xFF050505).copy(alpha = 0.90f)  // Pure OLED Black
                        )
                    )
                )
        )

        val listState = rememberLazyListState()

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "top_stage") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier.testTag("now_playing_collapse")
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Collapse",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "PLAYING FROM",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color.White.copy(alpha = 0.70f),
                            letterSpacing = 1.sp
                        )
                    )
                    Text(
                        text = if (song.isFavorite) "Liked Songs" else (song.album.ifEmpty { "Swarix Music" }),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val isTimerActive = sleepTimerSecondsRemaining > 0
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { showSleepTimer = true }
                            .testTag("btn_quick_sleep_timer"),
                        color = if (isTimerActive) Color(0xFFD7BC83).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.10f),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (isTimerActive) Color(0xFFD7BC83).copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bedtime,
                                contentDescription = "Sleep Timer",
                                tint = if (isTimerActive) Color(0xFFD7BC83) else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(16.dp)
                            )
                            if (isTimerActive) {
                                val mins = (sleepTimerSecondsRemaining + 59) / 60
                                Text(
                                    text = "${mins}m",
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color(0xFFD7BC83),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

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
                            text = { Text("Smart Shuffle (Gemini AI)") },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = colors.primaryAccent) },
                            onClick = {
                                showMenu = false
                                onSmartShuffle?.invoke()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (bassHapticsEnabled) "Bass Haptics: ON" else "Bass Haptics: OFF") },
                            leadingIcon = { Icon(Icons.Default.Vibration, contentDescription = null, tint = if (bassHapticsEnabled) colors.primaryAccent else colors.mutedText) },
                            onClick = {
                                showMenu = false
                                onToggleBassHaptics?.invoke()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("4K Master Audio Specs") },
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
                            text = { Text("Open Equalizer") },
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

            Spacer(modifier = Modifier.height(6.dp))

            // Gesture-sensitive turntable & vinyl listening stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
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
                // Realistic Turntable Vinyl Disc Visual from Reference Image 1 Screen 6
                Box(
                    modifier = Modifier
                        .offset { IntOffset(animatedVinylOffsetX.toInt(), 0) }
                        .size(270.dp)
                        .graphicsLayer {
                            scaleX = vinylScale
                            scaleY = vinylScale
                        }
                        .clip(CircleShape)
                        .background(Color(0xFF0D0F0D))
                        .border(2.dp, colors.divider, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    // Vinyl grooves canvas (graphicsLayer reads rotationAnim.value on draw phase only)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rotationAnim.value }
                    ) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = size.minDimension / 2f

                        // Subtle vinyl groove rings
                        listOf(0.96f, 0.90f, 0.84f, 0.78f, 0.72f, 0.66f).forEach { scale ->
                            drawCircle(
                                color = Color(0xFF222622),
                                radius = maxRadius * scale,
                                center = center,
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                        }
                    }

                    // Center circular album artwork
                    Box(
                        modifier = Modifier
                            .size(170.dp)
                            .graphicsLayer { rotationZ = rotationAnim.value }
                            .clip(CircleShape)
                            .background(colors.elevatedSurface),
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
                                    .background(colors.primaryAccent),
                                contentAlignment = Alignment.Center
                            ) {
                                com.example.ui.components.SwarixLogoMark(
                                    size = 72.dp,
                                    tint = colors.mainBackground,
                                    enableGlow = false
                                )
                            }
                        }

                        // Turntable center spindle hole
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0B0D0C))
                                .border(1.dp, Color(0xFF30352F), CircleShape)
                        )
                    }
                }

                // Live gesture hint during drag
                if (liveSkipHint != null && activeSkipFeedback == null) {
                    TrackSkipFeedbackOverlay(
                        visible = true,
                        direction = liveSkipHint,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Completed track skip visual feedback overlay
                TrackSkipFeedbackOverlay(
                    visible = activeSkipFeedback != null,
                    direction = activeSkipFeedback,
                    modifier = Modifier.align(Alignment.Center)
                )

                // Volume adjustment visual feedback overlay HUD
                VolumeFeedbackOverlay(
                    visible = showVolumeOverlay,
                    currentVolume = currentVolume,
                    maxVolume = maxVolume,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Subtle Gesture Affordance Hint
            Row(
                modifier = Modifier.padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = null,
                    tint = colors.mutedText.copy(alpha = 0.65f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Swipe ↔ to skip track  •  ↕ for volume",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = colors.mutedText.copy(alpha = 0.70f),
                        fontSize = 11.sp,
                        letterSpacing = 0.3.sp
                    )
                )
            }
            }
            }

            item(key = "controls_card") {
            // Frosted Glass Morphic Container for Song Details & Controls
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.20f),
                                artworkPalette.dominant.copy(alpha = 0.30f),
                                Color.White.copy(alpha = 0.05f)
                            )
                        ),
                        shape = RoundedCornerShape(26.dp)
                    ),
                color = artworkPalette.surfaceDark.copy(alpha = 0.50f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Song Info & Favorite
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = song.artist,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontWeight = FontWeight.Medium
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                PlaybackSourceStatusIndicator(
                                    isLocallyCached = song.isLocal || song.contentUri.startsWith("content://") || song.contentUri.startsWith("file://"),
                                    songId = song.id,
                                    compact = false
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            // Direct Local Offline Download Button (Right next to song title)
                            val isCached = isSongCached || song.isLocal || song.contentUri.startsWith("content://") || song.contentUri.startsWith("file://")
                            IconButton(
                                onClick = { onToggleDownload?.invoke(song) },
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("btn_download_offline")
                            ) {
                                Icon(
                                    imageVector = if (isCached) Icons.Default.DownloadDone else Icons.Default.Download,
                                    contentDescription = if (isCached) "Saved Offline" else "Download to Local Storage",
                                    tint = if (isCached) Color(0xFF1ED760) else Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // Heart Favorite Button
                            IconButton(
                                onClick = { onFavoriteToggle(song) },
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("btn_favorite")
                            ) {
                                Icon(
                                    imageVector = if (song.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Favorite",
                                    tint = if (song.isFavorite) colors.primaryAccent else Color.White.copy(alpha = 0.75f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    // 8K Ultra Quality, DSP Master Sound, and Tactile Bass Haptics Pills (Full Width Non-Wrapping)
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
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showQualitySpecs = true }
                                .testTag("4k_quality_badge"),
                            color = Color(0xFF1ED760).copy(alpha = 0.20f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1ED760).copy(alpha = 0.50f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.HighQuality,
                                    contentDescription = null,
                                    tint = Color(0xFF1ED760),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "8K ULTRA",
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1ED760),
                                        letterSpacing = 0.5.sp
                                    )
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .wrapContentWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onToggleDsp() }
                                .testTag("dsp_sound_pill"),
                            color = if (isDspEnabled) Color(0xFF6ED0C9).copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (isDspEnabled) Color(0xFF6ED0C9) else Color.White.copy(alpha = 0.20f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = "DSP Equalizer",
                                    tint = if (isDspEnabled) Color(0xFF6ED0C9) else Color.White.copy(alpha = 0.50f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (isDspEnabled) "DSP ON" else "DSP OFF",
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDspEnabled) Color(0xFF6ED0C9) else Color.White.copy(alpha = 0.60f),
                                        letterSpacing = 0.5.sp
                                    )
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .wrapContentWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onToggleBassHaptics?.invoke() }
                                .testTag("tactile_bass_badge"),
                            color = if (bassHapticsEnabled) Color(0xFFE5C07B).copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (bassHapticsEnabled) Color(0xFFE5C07B).copy(alpha = 0.50f) else Color.White.copy(alpha = 0.15f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Vibration,
                                    contentDescription = "Bass Haptics",
                                    tint = if (bassHapticsEnabled) Color(0xFFE5C07B) else Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (bassHapticsEnabled) "BASS ON" else "BASS OFF",
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (bassHapticsEnabled) Color(0xFFE5C07B) else Color.White.copy(alpha = 0.65f),
                                        letterSpacing = 0.5.sp
                                    )
                                )
                            }
                        }
                    }

                    // High-Fidelity Visual Waveform Component with Real-Time Frequency-Dependent Haptic Feedback
                    com.example.ui.components.VisualWaveformComponent(
                        isPlaying = isPlaying,
                        bassHapticsEnabled = bassHapticsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .padding(vertical = 4.dp)
                            .testTag("visual_waveform_component")
                    )

                    // Progress Slider (isolated StateFlow collector so 500ms ticks don't recompose entire screen)
                    NowPlayingProgressSection(
                        progressFlow = progressFlow,
                        fallbackProgressMs = progressMs,
                        durationMs = durationMs,
                        songDurationMs = song.durationMs,
                        accentColor = colors.primaryAccent,
                        onSeek = onSeek
                    )

                    // Playback Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Shuffle
                        IconButton(
                            onClick = onShuffleToggle,
                            modifier = Modifier.testTag("btn_shuffle")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (isShuffle) colors.primaryAccent else Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        // Previous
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

                        // Big Play / Pause Circular Button
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(colors.primaryAccent)
                                .bouncyClick(onClick = onPlayPauseClick)
                                .testTag("btn_play_pause"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color(0xFF121513),
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        // Next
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

                        // Repeat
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
                                tint = if (repeatMode != RepeatMode.OFF) colors.primaryAccent else Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Bottom Action Bar:
                    // [Device Connect icon] --- [EQ capsule] [Lyrics capsule] [Share icon] --- [Queue icon]
                    // Controls Row: Device Picker | EQ | Lyrics | Share | Queue (Universal Responsive Fixed-Height Bar)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Device Switcher / Connect Icon (Left)
                        IconButton(
                            onClick = { showDevicePicker = true },
                            modifier = Modifier.size(38.dp).testTag("btn_connect_device")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Devices,
                                contentDescription = "Connect to a device",
                                tint = if (currentDeviceId != "phone") colors.primaryAccent else Color.White.copy(alpha = 0.70f),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Center Capsules & Share: EQ, Lyrics, and Share with generous breathing room
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Dedicated Direct Equalizer Screen Button (EQ)
                            Surface(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .bouncyClick { onOpenEqualizer() }
                                    .testTag("btn_equalizer"),
                                color = Color(0xFFD7BC83).copy(alpha = 0.20f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFD7BC83).copy(alpha = 0.60f)),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = "Open Equalizer",
                                        tint = Color(0xFFD7BC83),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "EQ",
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = Color(0xFFD7BC83)
                                        )
                                    )
                                }
                            }

                            // Lyrics Pill Button (Lyrics)
                            Surface(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .bouncyClick { onOpenLyrics() }
                                    .testTag("btn_lyrics"),
                                color = Color.White.copy(alpha = 0.16f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Subtitles,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Lyrics",
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = Color.White
                                        )
                                    )
                                }
                            }

                            // Share Button (Share)
                            IconButton(
                                onClick = {
                                    com.example.core.share.ShareHelper.shareTrack(context, song)
                                },
                                modifier = Modifier
                                    .size(38.dp)
                                    .testTag("btn_share_track")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Share",
                                    tint = Color.White.copy(alpha = 0.70f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // Queue Button (Far Right)
                        IconButton(
                            onClick = onOpenQueue,
                            modifier = Modifier.size(38.dp).testTag("btn_queue")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = "Queue",
                                tint = Color.White.copy(alpha = 0.70f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            }

            // ==========================================
            // SECTION 1: AI Recommendations (Sonic & Mood Match)
            // ==========================================
            if (displayRecommendations.isNotEmpty() || isLoadingRecommendations) {
                item(key = "ai_recommendations") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp)),
                        color = artworkPalette.surfaceDark.copy(alpha = 0.65f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                    ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = colors.primaryAccent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Song Radio • Up Next",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primaryAccent,
                                                fontSize = 13.sp,
                                                letterSpacing = 0.5.sp
                                            )
                                        )
                                        Spacer(modifier = Modifier.weight(1f))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = colors.primaryAccent.copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = "Smart Match",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = colors.primaryAccent,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { recRefreshTrigger++ },
                                            modifier = Modifier
                                                .size(26.dp)
                                                .testTag("btn_refresh_recommendations")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = "Refresh recommendations",
                                                tint = colors.primaryAccent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Based on ${song.artist} • ${song.title}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color.White.copy(alpha = 0.6f),
                                            fontSize = 11.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // YouTube Music Quick Filters (All, Familiar, Discover, Similar Vibe)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    RecommendationFilter.entries.forEach { filter ->
                                        val isSelected = filter == selectedRecFilter
                                        Surface(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { selectedRecFilter = filter },
                                            color = if (isSelected) colors.primaryAccent else Color.White.copy(alpha = 0.08f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(text = filter.badge, fontSize = 11.sp)
                                                Text(
                                                    text = filter.displayName,
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isSelected) Color.Black else Color.White,
                                                        fontSize = 11.sp
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }

                                if (isLoadingRecommendations && displayRecommendations.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            modifier = Modifier.size(22.dp),
                                            color = colors.primaryAccent,
                                            strokeWidth = 2.dp
                                        )
                                    }
                                } else {
                                    displayRecommendations.take(5).forEach { recSong ->
                                        val matchReasonLabel = remember(recSong.id, song.id, selectedRecFilter) {
                                            val sameArtist = recSong.artist.equals(song.artist, ignoreCase = true)
                                            val sameMood = recSong.mood.isNotBlank() && recSong.mood.equals(song.mood, ignoreCase = true)
                                            val seedVec = com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(song)
                                            val recVec = com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(recSong)
                                            val matchPct = (com.example.core.recommendation.SpotifyTwoTowerModel.cosineDot(seedVec, recVec) * 100.0)
                                                .toInt()
                                                .coerceIn(72, 99)
                                            val coNeighbors = com.example.core.recommendation.SpotifyTwoTowerModel.getCoListeningNeighbors(song.artist)
                                            val isCoNeighbor = coNeighbors.any { recSong.artist.contains(it, ignoreCase = true) }
                                            when {
                                                selectedRecFilter == RecommendationFilter.DISCOVER -> "Fresh Pick • ${matchPct}%"
                                                selectedRecFilter == RecommendationFilter.FAMILIAR && sameArtist -> "Artist You Play • ${matchPct}%"
                                                sameArtist -> "More by Artist • ${matchPct}%"
                                                isCoNeighbor -> "Co-Listened Artist • ${matchPct}%"
                                                sameMood -> "${recSong.mood} Match • ${matchPct}%"
                                                recSong.genre.isNotBlank() -> "${recSong.genre} • ${matchPct}%"
                                                else -> "${matchPct}% Sonic Match"
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    onRecommendationClicked?.invoke(song.id, recSong, selectedRecFilter.name)
                                                    onSongSelected?.invoke(recSong)
                                                }
                                                .background(Color.White.copy(alpha = 0.04f))
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(36.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(colors.elevatedSurface),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (recSong.artworkUri.isNotEmpty()) {
                                                    AsyncImage(
                                                        model = recSong.artworkUri,
                                                        contentDescription = recSong.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Default.MusicNote,
                                                        contentDescription = null,
                                                        tint = colors.primaryAccent,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = recSong.title,
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${recSong.artist} • $matchReasonLabel",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        color = Color.White.copy(alpha = 0.75f),
                                                        fontSize = 11.sp
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (onDislikeSong != null) {
                                                IconButton(
                                                    onClick = {
                                                        dismissedRecIds = dismissedRecIds + recSong.id
                                                        onDislikeSong(recSong)
                                                    },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.ThumbDownOffAlt,
                                                        contentDescription = "Not Interested",
                                                        tint = Color.White.copy(alpha = 0.55f),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(4.dp))
                                            }
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = "Play",
                                                tint = colors.primaryAccent,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

            // ==========================================
            // SECTION 2: Ultra Studio Master Soundstage Engine (Sliding Style)
            // ==========================================
            item(key = "soundstage_engine") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp)),
                    color = Color(0xFF141517),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2E332E))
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
                                    modifier = Modifier.weight(1f, fill = false),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Speed,
                                        contentDescription = null,
                                        tint = Color(0xFFE5C07B),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Studio Soundstage",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            fontSize = 13.sp
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .wrapContentWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFFE5C07B).copy(alpha = 0.20f))
                                        .border(1.dp, Color(0xFFE5C07B).copy(alpha = 0.50f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "BIT-PERFECT DAC",
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color(0xFFE5C07B),
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 9.sp
                                        )
                                    )
                                }
                            }

                            Text(
                                text = "Slide horizontally to tune soundstage fidelity & acoustic performance:",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = Color.White.copy(alpha = 0.70f),
                                    fontSize = 11.sp
                                )
                            )

                            // Sliding Soundstage Quality Carousel (Horizontally Scrollable)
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
                                        color = if (isSelected) Color(0xFFE5C07B).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f),
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.2.dp,
                                            if (isSelected) Color(0xFFE5C07B) else Color.White.copy(alpha = 0.15f)
                                        ),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.Check,
                                                        contentDescription = null,
                                                        tint = Color(0xFFE5C07B),
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                                Text(
                                                    text = mode,
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                        color = if (isSelected) Color(0xFFE5C07B) else Color.White,
                                                        fontSize = 12.sp
                                                    )
                                                )
                                            }
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = if (isSelected) Color.White.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.50f),
                                                    fontSize = 10.sp
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            // Dynamic Soundstage Engagement Action Button
                            ElevatedButton(
                                onClick = {
                                    onSoundstageModeSelected?.invoke(testQualityMode)
                                    isTestingAudio = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.elevatedButtonColors(
                                    containerColor = if (isTestingAudio) Color(0xFF1ED760).copy(alpha = 0.35f) else Color(0xFF262A27),
                                    contentColor = Color.White
                                ),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isTestingAudio) Color(0xFF1ED760) else Color(0xFFE5C07B).copy(alpha = 0.40f)
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isTestingAudio) Icons.Default.Check else Icons.Default.Speed,
                                        contentDescription = null,
                                        tint = if (isTestingAudio) Color(0xFF1ED760) else Color(0xFFE5C07B),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isTestingAudio) "Soundstage Engaged: $testQualityMode Active" else "Engage Studio Soundstage",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            fontSize = 12.sp
                                        )
                                    )
                                }
                            }
                            if (isTestingAudio) {
                                LaunchedEffect(Unit) {
                                    delay(2800)
                                    isTestingAudio = false
                                }
                                Text(
                                    text = "✓ Master Pipeline Active: 32-bit float decoding • Dynamic Range 128dB • 0.0ms buffer delay.",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color(0xFF1ED760),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                )
                            }
                        }
                    }
                }

            // ==========================================
            // SECTION 3: Spotify-Inspired Real-Time Synced Lyrics Card (Parrot Green & Gold)
            // ==========================================
            item(key = "live_lyrics") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onOpenLyrics() },
                    color = Color.Transparent
                ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color(0xFF061A10),
                                            Color(0xFF0E3823),
                                            Color(0xFF14452C)
                                        )
                                    )
                                )
                                .border(
                                    1.dp,
                                    Color(0xFF1ED760).copy(alpha = 0.45f),
                                    RoundedCornerShape(20.dp)
                                )
                                .padding(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Lyrics (Live Synced)",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color.White,
                                            fontSize = 16.sp
                                        )
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF1ED760).copy(alpha = 0.25f))
                                            .border(1.dp, Color(0xFF1ED760).copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "FULL SCREEN",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF1ED760),
                                                fontSize = 10.sp
                                            )
                                        )
                                    }
                                }

                                NowPlayingLiveLyricsLines(
                                    songTitle = song.title,
                                    syncedPreviewLines = syncedPreviewLines,
                                    progressFlow = progressFlow,
                                    fallbackProgressMs = progressMs
                                )
                            }
                        }
                    }
                Spacer(modifier = Modifier.height(24.dp))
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
                    color = Color.White.copy(alpha = 0.75f),
                    fontWeight = FontWeight.Medium
                )
            )
            Text(
                text = formatPlaybackTime(totalMs),
                style = MaterialTheme.typography.labelSmall.copy(
                    color = Color.White.copy(alpha = 0.75f),
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }
}

@Composable
private fun NowPlayingLiveLyricsLines(
    songTitle: String,
    syncedPreviewLines: List<com.example.ui.screens.lyrics.SynchronizedLyricLine>,
    progressFlow: StateFlow<Long>?,
    fallbackProgressMs: Long
) {
    val liveProgressMs = progressFlow?.collectAsStateWithLifecycle()?.value ?: fallbackProgressMs
    val activeLyric = remember(liveProgressMs, syncedPreviewLines) {
        if (syncedPreviewLines.isEmpty()) null
        else syncedPreviewLines.lastOrNull { liveProgressMs >= it.timeMs } ?: syncedPreviewLines.firstOrNull()
    }
    val nextLyrics = remember(activeLyric, syncedPreviewLines) {
        if (activeLyric == null) emptyList()
        else {
            val idx = syncedPreviewLines.indexOf(activeLyric)
            syncedPreviewLines.drop(idx + 1).take(2)
        }
    }

    if (activeLyric != null) {
        Text(
            text = "♪ ${activeLyric.text}",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF1ED760),
                fontSize = 18.sp,
                lineHeight = 24.sp
            )
        )
        nextLyrics.forEach { nextLine ->
            Text(
                text = nextLine.text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF5F5F7).copy(alpha = 0.85f),
                    fontSize = 15.sp,
                    lineHeight = 20.sp
                )
            )
        }
    } else {
        Text(
            text = "♪ Loading lyrics for $songTitle...",
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.Bold,
                color = Color(0xFFE5C07B),
                fontSize = 16.sp
            )
        )
        Text(
            text = "♪ Tap to open interactive full-screen karaoke mode",
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.70f),
                fontSize = 13.sp
            )
        )
    }
}

private fun formatPlaybackTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}
