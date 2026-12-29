package com.example.ui.screens.settings

import com.example.BuildConfig
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.components.SleepTimerDialog
import com.example.ui.theme.LocalSwarixColors
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.example.core.model.Song
import com.example.playback.HapticIntensity
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    currentTheme: ThemeMode,
    audioQuality: String,
    equalizerPresetName: String = "Flat",
    isEqualizerEnabled: Boolean = false,
    crossfadeEnabled: Boolean = true,
    crossfadeSeconds: Int = 5,
    appleAutomixEnabled: Boolean = true,
    appleAutomixSeconds: Int = 10,
    onToggleAppleAutomix: (Boolean) -> Unit = {},
    onAppleAutomixSecondsChange: (Int) -> Unit = {},
    sleepTimerMinutesRemaining: Int = 0,
    sleepTimerSecondsRemaining: Int = 0,
    isSleepTimerFading: Boolean = false,
    sleepTimerFadeSeconds: Int = 60,
    language: String = "en",
    region: String = "Global",
    bassHapticsEnabled: Boolean = false,
    bassHapticsIntensity: HapticIntensity = HapticIntensity.MEDIUM,
    onBassHapticsToggle: (Boolean) -> Unit = {},
    onBassHapticsIntensityChange: (HapticIntensity) -> Unit = {},
    onThemeChange: (ThemeMode) -> Unit,
    onAudioQualityChange: (String) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenCrossfade: () -> Unit,
    onOpenDownloads: () -> Unit,
    onSetSleepTimer: (minutes: Int, fadeSeconds: Int, isEndOfTrack: Boolean) -> Unit,
    onCancelSleepTimer: () -> Unit = {},
    onAddSleepTimerMinutes: (Int) -> Unit = {},
    onClearHistory: () -> Unit,
    onLanguageChange: (String) -> Unit,
    onRegionChange: (String) -> Unit,
    batterySaverEnabled: Boolean,
    onBatterySaverToggle: (Boolean) -> Unit,
    batteryLevel: Int = 100,
    isLowBattery: Boolean = false,
    isBatterySaverEngaged: Boolean = false,
    offlineModeEnabled: Boolean,
    onOfflineModeToggle: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit = {},
    library: List<Song> = emptyList(),
    voiceCommandHistory: List<com.example.ui.MainViewModel.VoiceCommandHistoryItem> = emptyList(),
    onRetriggerVoiceCommand: (com.example.ui.MainViewModel.VoiceCommandHistoryItem) -> Unit = {},
    onClearVoiceCommandHistory: () -> Unit = {},
    playbackHealthStatus: String = "Healthy (Connected)",
    playbackRecoveryCount: Int = 0,
    onResetPlayer: () -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
    isAudioNormalizationEnabled: Boolean = true,
    onToggleAudioNormalization: (Boolean) -> Unit = {},
    isSmartAutoplayEnabled: Boolean = true,
    onToggleSmartAutoplay: (Boolean) -> Unit = {},
    isPersonalizationEnabled: Boolean = true,
    onTogglePersonalization: (Boolean) -> Unit = {},
    explorationRatePct: Int = 30,
    onExplorationRateChange: (Int) -> Unit = {},
    recommendationMetrics: com.example.core.recommendation.RecommendationQualityMetrics = com.example.core.recommendation.RecommendationQualityMetrics(),
    aiDjMode: com.example.core.ai.AiDjMode = com.example.core.ai.AiDjMode.OFF,
    onAiDjModeChange: (com.example.core.ai.AiDjMode) -> Unit = {},
    userName: String = "Ritik Kumar",
    userAvatar: String = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200&auto=format&fit=crop&q=80",
    onUpdateProfile: (String, String) -> Unit = { _, _ -> },
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSwarixColors.current
    val uriHandler = LocalUriHandler.current

    var showThemeDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showRegionDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showWakeUpDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showVoiceHistoryDialog by remember { mutableStateOf(false) }
    var showEditProfileDialog by remember { mutableStateOf(false) }

    var editedName by remember(userName) { mutableStateOf(userName) }
    var editedAvatar by remember(userAvatar) { mutableStateOf(userAvatar) }

    if (showEditProfileDialog) {
        val presetAvatars = listOf(
            "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200&auto=format&fit=crop&q=80",
            "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=200&auto=format&fit=crop&q=80",
            "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=200&auto=format&fit=crop&q=80",
            "https://images.unsplash.com/photo-1517841905240-472988babdf9?w=200&auto=format&fit=crop&q=80"
        )
        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            title = {
                Text(
                    text = "Edit Profile & Avatar",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText
                    )
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    androidx.compose.material3.OutlinedTextField(
                        value = editedName,
                        onValueChange = { editedName = it },
                        label = { Text("Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFF1ED760),
                            unfocusedBorderColor = colors.divider,
                            focusedTextColor = colors.primaryText,
                            unfocusedTextColor = colors.primaryText
                        )
                    )

                    Text(
                        text = "Choose Profile Avatar:",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.secondaryText
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        presetAvatars.forEach { avatarUrl ->
                            val isSelected = editedAvatar == avatarUrl
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) Color(0xFF1ED760) else colors.divider,
                                        shape = CircleShape
                                    )
                                    .clickable { editedAvatar = avatarUrl }
                            ) {
                                AsyncImage(
                                    model = avatarUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateProfile(editedName, editedAvatar)
                        showEditProfileDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1ED760))
                ) {
                    Text("Save Changes", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text("Cancel", color = colors.secondaryText)
                }
            },
            containerColor = colors.elevatedSurface
        )
    }

    if (showWakeUpDialog) {
        com.example.ui.components.MusicWakeUpDialog(
            library = library,
            onDismiss = { showWakeUpDialog = false }
        )
    }

    if (showVoiceHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showVoiceHistoryDialog = false },
            title = { Text("Voice Command History", color = colors.primaryText) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (voiceCommandHistory.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No voice commands recorded yet.", color = colors.mutedText)
                        }
                    } else {
                        androidx.compose.foundation.lazy.LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(voiceCommandHistory.size) { index ->
                                val item = voiceCommandHistory[index]
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onRetriggerVoiceCommand(item)
                                            showVoiceHistoryDialog = false
                                        },
                                    color = colors.elevatedSurface
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = "\"${item.spokenText}\"",
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primaryAccent
                                            )
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = item.resultMessage,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = colors.primaryText
                                            )
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Tap to re-trigger • ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(item.timestamp))}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = colors.mutedText,
                                                fontSize = 10.sp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVoiceHistoryDialog = false }) {
                    Text("Close", color = colors.primaryAccent)
                }
            },
            dismissButton = {
                if (voiceCommandHistory.isNotEmpty()) {
                    TextButton(onClick = { onClearVoiceCommandHistory() }) {
                        Text("Clear History", color = Color.Red)
                    }
                }
            },
            containerColor = colors.surface
        )
    }

    var showVoiceHelpDialog by remember { mutableStateOf(false) }

    if (showVoiceHelpDialog) {
        AlertDialog(
            onDismissRequest = { showVoiceHelpDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(imageVector = Icons.Default.Help, contentDescription = null, tint = colors.primaryAccent)
                    Text("Voice Commands Guide", color = colors.primaryText, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(350.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    androidx.compose.foundation.lazy.LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            VoiceHelpCategory(
                                title = "1. Playback Control",
                                commands = listOf(
                                    "\"Play\" or \"Resume\" - Resumes music playback",
                                    "\"Pause\" or \"Stop\" - Pauses current track",
                                    "\"Next\" or \"Skip\" - Skips to next song",
                                    "\"Previous\" or \"Back\" - Plays previous song",
                                    "\"Smart Shuffle\" - Triggers AI time-of-day shuffle"
                                )
                            )
                        }
                        item {
                            VoiceHelpCategory(
                                title = "2. Mood Radio Stations",
                                commands = listOf(
                                    "\"Play Chill music\" - Starts chill lo-fi station",
                                    "\"Start Focus station\" - Plays deep work playlist",
                                    "\"Workout energy\" - High-tempo workout station",
                                    "\"Relax music\" - Calm meditation tunes",
                                    "\"Party mode\" - Upbeat party dance tracks"
                                )
                            )
                        }
                        item {
                            VoiceHelpCategory(
                                title = "3. Equalizer Presets",
                                commands = listOf(
                                    "\"Boost bass\" / \"Heavy bass\" - Max sub-bass boost",
                                    "\"Acoustic preset\" - Warm string clarity",
                                    "\"Vocal boost\" - Prominent 1-4kHz vocal presence",
                                    "\"Rock preset\" / \"Electronic mode\" - Genre tuning",
                                    "\"Reset equalizer\" - Flat studio curve"
                                )
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVoiceHelpDialog = false }) {
                    Text("Got It", color = colors.primaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = colors.surface
        )
    }

    // Theme Dialog
    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Choose Theme", color = colors.primaryText) },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onThemeChange(mode)
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = currentTheme == mode,
                                onClick = {
                                    onThemeChange(mode)
                                    showThemeDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = colors.primaryAccent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when (mode) {
                                    ThemeMode.DARK -> "Dark Theme (Default)"
                                    ThemeMode.LIGHT -> "Light Theme"
                                    ThemeMode.SYSTEM -> "Follow System"
                                },
                                color = colors.primaryText
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("Close", color = colors.primaryAccent)
                }
            },
            containerColor = colors.elevatedSurface
        )
    }

    // Audio Quality Dialog
    if (showQualityDialog) {
        val qualities = listOf(
            "8K Ultra Studio Master (Lossless Hi-Res)",
            "4K Premium Master (320 kbps)",
            "Standard (128 kbps)",
            "Data Saver (64-96 kbps - Ultra Fast / Weak Network)"
        )
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = { Text("Audio Streaming Quality", color = colors.primaryText) },
            text = {
                Column {
                    qualities.forEach { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAudioQualityChange(q)
                                    showQualityDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = audioQuality == q,
                                onClick = {
                                    onAudioQualityChange(q)
                                    showQualityDialog = false
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = colors.primaryAccent)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = q, color = colors.primaryText)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) {
                    Text("Close", color = colors.primaryAccent)
                }
            },
            containerColor = colors.elevatedSurface
        )
    }

    // Sleep Timer Dialog with Gradual Volume Fade-Out
    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentMinutes = sleepTimerMinutesRemaining,
            secondsRemaining = sleepTimerSecondsRemaining,
            isFadingOut = isSleepTimerFading,
            onSetSleepTimer = onSetSleepTimer,
            onCancelTimer = onCancelSleepTimer,
            onAddMinutes = onAddSleepTimerMinutes,
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    // Clear History Dialog
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text("Clear Listening History?", color = colors.primaryText) },
            text = {
                Text(
                    text = "This will remove your recently played songs and listening statistics from the device.",
                    color = colors.secondaryText
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearHistoryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error)
                ) {
                    Text("Clear", color = colors.primaryText)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text("Cancel", color = colors.secondaryText)
                }
            },
            containerColor = colors.elevatedSurface
        )
    }

    // About Swarix Dialog
    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.example.ui.components.SwarixLogoMark(
                        size = 32.dp,
                        enableGlow = false
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Swarix", color = colors.primaryText, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} (Liquid Glass & Dolby Atmos Edition)",
                        style = MaterialTheme.typography.labelLarge.copy(color = colors.primaryAccent)
                    )
                    Text(
                        text = "Tagline: Sound for Every Story.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = colors.primaryText)
                    )
                    Text(
                        text = "Built with Kotlin, Jetpack Compose, Material 3, AndroidX Media3 ExoPlayer, and Room Database. Designed for 8K ultra high fidelity audio and personalized listening without paywalls.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = colors.secondaryText)
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    // Developer & Maintainer Clickable Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                uriHandler.openUri("https://ritikkumarai.vercel.app/")
                            },
                        color = colors.primaryAccent.copy(alpha = 0.12f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Maintained & Developed by",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = colors.mutedText,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                                Text(
                                    text = "Ritik Kumar",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        color = colors.primaryAccent,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                                Text(
                                    text = "ritikkumarai.vercel.app ↗",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = colors.secondaryText
                                    )
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.OpenInNew,
                                contentDescription = "Open Portfolio",
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) {
                    Text("Close", color = colors.primaryAccent)
                }
            },
            containerColor = colors.elevatedSurface
        )
    }

    val isDark = colors.mainBackground.luminance() < 0.5f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.mainBackground)
    ) {
        // Subtle Ambient Obsidian + Champagne Liquid-Glass light wave glow background
        if (isDark) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFE5C07B).copy(alpha = 0.10f),
                            Color(0xFF425474).copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.85f, h * 0.14f),
                        radius = w * 0.9f
                    ),
                    center = Offset(w * 0.85f, h * 0.14f),
                    radius = w * 0.9f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF4F6488).copy(alpha = 0.11f),
                            Color(0xFFE5C07B).copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.15f, h * 0.62f),
                        radius = w * 0.85f
                    ),
                    center = Offset(w * 0.15f, h * 0.62f),
                    radius = w * 0.85f
                )
                val wavePath = Path().apply {
                    moveTo(0f, h * 0.16f)
                    cubicTo(w * 0.35f, h * 0.08f, w * 0.65f, h * 0.24f, w, h * 0.12f)
                }
                drawPath(
                    path = wavePath,
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color(0xFFE5C07B).copy(alpha = 0.22f), Color.Transparent)
                    ),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (isDark) Color.White.copy(alpha = 0.07f) else colors.surface)
                        .border(1.dp, Color.White.copy(alpha = if (isDark) 0.18f else 0.5f), CircleShape)
                        .clickable { onBackClick() }
                        .testTag("settings_back_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.primaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText
                    )
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Luxury Profile Hero Card (Avatar with halo glow + Golden Crown badge)
                item {
                    GlassSettingsCard(
                        cornerRadius = 24.dp,
                        onClick = { showEditProfileDialog = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.size(62.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(CircleShape)
                                        .background(colors.primaryAccent.copy(alpha = 0.18f))
                                        .border(
                                            width = 2.dp,
                                            brush = Brush.sweepGradient(
                                                listOf(
                                                    Color(0xFF8CD6FF),
                                                    colors.primaryAccent,
                                                    Color(0xFFFFFFFF),
                                                    colors.primaryAccent,
                                                    Color(0xFF8CD6FF)
                                                )
                                            ),
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = userAvatar,
                                        contentDescription = "Profile Avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(2.dp)
                                            .clip(CircleShape)
                                    )
                                }
                                // Golden Crown Badge
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(colors.primaryAccent)
                                        .border(1.5.dp, Color(0xFF10141B), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Pro Badge",
                                        tint = Color(0xFF10141B),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = userName,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primaryText
                                    )
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Tap to edit username & avatar",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = colors.secondaryText
                                    )
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Edit Profile",
                                tint = colors.mutedText
                            )
                        }
                    }
                }

                // Setting Items
                item {
                    SettingsSectionHeader("AUDIO & PLAYBACK", icon = Icons.Default.GraphicEq)
                }

                item {
                    SettingsRow(
                        icon = Icons.Default.GraphicEq,
                        title = "Audio Quality",
                        value = audioQuality,
                        onClick = { showQualityDialog = true }
                    )
                }

                item {
                    GlassSettingsCard(onClick = onOpenEqualizer) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Equalizer,
                                contentDescription = null,
                                tint = colors.secondaryText,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(0.9f)) {
                                Text(
                                    text = "Equalizer",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.primaryText
                                    )
                                )
                                Text(
                                    text = if (isEqualizerEnabled) "$equalizerPresetName • Active" else "Bypassed ($equalizerPresetName)",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = if (isEqualizerEnabled) colors.primaryAccent else colors.mutedText
                                    )
                                )
                            }
                            // Inline Golden Audio Waveform Curve matching Mockup
                            Canvas(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .padding(horizontal = 6.dp)
                            ) {
                                val w = size.width
                                val h = size.height
                                val mid = h * 0.62f
                                val glowPath = Path().apply {
                                    moveTo(0f, mid)
                                    cubicTo(w * 0.16f, mid, w * 0.25f, h * 0.10f, w * 0.36f, h * 0.16f)
                                    cubicTo(w * 0.48f, h * 0.22f, w * 0.56f, h * 0.90f, w * 0.68f, h * 0.78f)
                                    cubicTo(w * 0.78f, h * 0.68f, w * 0.86f, h * 0.35f, w, mid)
                                }
                                drawPath(
                                    path = glowPath,
                                    color = colors.primaryAccent.copy(alpha = 0.26f),
                                    style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                                )
                                drawPath(
                                    path = glowPath,
                                    brush = Brush.horizontalGradient(
                                        listOf(
                                            Color.Transparent,
                                            colors.primaryAccent,
                                            Color(0xFFFFE4A8),
                                            colors.primaryAccent,
                                            Color.Transparent
                                        )
                                    ),
                                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.mutedText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                item {
                    GlassSettingsCard(onClick = onOpenCrossfade) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (appleAutomixEnabled) colors.primaryAccent else colors.secondaryText,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Seamless Track Sync (Overlap)",
                                        style = MaterialTheme.typography.bodyLarge.copy(
                                            fontWeight = FontWeight.Medium,
                                            color = colors.primaryText
                                        )
                                    )
                                    Text(
                                        text = if (appleAutomixEnabled)
                                            "On • Next track blends in ${appleAutomixSeconds}s early (e.g. 2:50 on a 3:00 track)"
                                        else
                                            "Off • Songs finish cleanly without overlapping",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = if (appleAutomixEnabled) colors.primaryAccent else colors.mutedText
                                        )
                                    )
                                }
                                Switch(
                                    checked = appleAutomixEnabled,
                                    onCheckedChange = onToggleAppleAutomix,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = colors.primaryAccent,
                                        uncheckedThumbColor = Color.White,
                                        uncheckedTrackColor = if (isDark) Color(0xFF282E3A) else colors.divider,
                                        uncheckedBorderColor = Color.White.copy(alpha = 0.14f)
                                    ),
                                    modifier = Modifier.testTag("switch_apple_automix")
                                )
                            }
                            if (appleAutomixEnabled) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(6, 8, 10, 12, 15).forEach { sec ->
                                        val selected = appleAutomixSeconds == sec
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onAppleAutomixSecondsChange(sec) }
                                                .testTag("automix_sec_${sec}"),
                                            color = if (selected) colors.primaryAccent else colors.elevatedSurface
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(vertical = 7.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${sec}s",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (selected) colors.mainBackground else colors.primaryText
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    SettingsRow(
                        icon = Icons.AutoMirrored.Filled.CompareArrows,
                        title = "Crossfade & Transition Curve",
                        value = if (crossfadeEnabled && crossfadeSeconds > 0) "${crossfadeSeconds}s" else "Off",
                        onClick = onOpenCrossfade
                    )
                }

                item {
                    GlassSettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = if (isAudioNormalizationEnabled) colors.primaryAccent else colors.secondaryText,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Loudness Normalizer",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.primaryText
                                    )
                                )
                                Text(
                                    text = "Even volume levels across all tracks",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = colors.mutedText
                                    )
                                )
                            }
                            Switch(
                                checked = isAudioNormalizationEnabled,
                                onCheckedChange = onToggleAudioNormalization,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = colors.primaryAccent,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = if (isDark) Color(0xFF282E3A) else colors.divider,
                                    uncheckedBorderColor = Color.White.copy(alpha = 0.14f)
                                )
                            )
                        }
                    }
                }

                item {
                    GlassSettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayCircle,
                                contentDescription = null,
                                tint = if (isSmartAutoplayEnabled) colors.primaryAccent else colors.secondaryText,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Smart Autoplay / Infinite Radio",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.primaryText
                                    )
                                )
                                Text(
                                    text = "Continuously plays similar songs when queue ends",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = colors.mutedText
                                )
                            )
                        }
                        Switch(
                            checked = isSmartAutoplayEnabled,
                            onCheckedChange = onToggleSmartAutoplay,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.mainBackground,
                                checkedTrackColor = colors.primaryAccent
                            )
                        )
                    }
                }
            }

            item {
                GlassSettingsCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Vibration,
                                contentDescription = null,
                                tint = if (bassHapticsEnabled) colors.primaryAccent else colors.secondaryText,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Bass Haptic Feedback",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.primaryText
                                    )
                                )
                                Text(
                                    text = "Tactile vibration synced with low-end kicks",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = colors.mutedText
                                    )
                                )
                            }
                            Switch(
                                checked = bassHapticsEnabled,
                                onCheckedChange = onBassHapticsToggle,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = colors.primaryAccent,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = if (isDark) Color(0xFF282E3A) else colors.divider,
                                    uncheckedBorderColor = Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag("switch_bass_haptics")
                            )
                        }

                        if (isBatterySaverEngaged) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp)),
                                color = colors.secondaryAccent.copy(alpha = 0.16f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.BatteryFull,
                                        contentDescription = null,
                                        tint = colors.secondaryAccent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Haptics suspended to save energy (Battery Saver active)",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = colors.secondaryAccent,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                }
                            }
                        }

                        if (bassHapticsEnabled) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    HapticIntensity.LOW to "Subtle",
                                    HapticIntensity.MEDIUM to "Balanced",
                                    HapticIntensity.HIGH to "Powerful"
                                ).forEach { (intensity, label) ->
                                    val selected = bassHapticsIntensity == intensity
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onBassHapticsIntensityChange(intensity) }
                                            .testTag("haptic_intensity_${label.lowercase()}"),
                                        color = if (selected) colors.primaryAccent else colors.elevatedSurface
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (selected) colors.mainBackground else colors.primaryText
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                val timerSubtitle = if (sleepTimerSecondsRemaining > 0) {
                    if (sleepTimerSecondsRemaining >= 999) {
                        "Active • End of track (gradual fade)"
                    } else {
                        val m = sleepTimerSecondsRemaining / 60
                        val s = sleepTimerSecondsRemaining % 60
                        if (isSleepTimerFading) "Fading out volume now..." else "Active • ${m}m ${s}s (fade ${sleepTimerFadeSeconds}s)"
                    }
                } else {
                    "Off (fades out volume)"
                }

                SettingsRow(
                    icon = Icons.Default.Timer,
                    title = "Sleep Timer",
                    value = timerSubtitle,
                    onClick = { showSleepTimerDialog = true }
                )
            }

            item {
                SettingsRow(
                    icon = Icons.Default.PlayCircle,
                    title = "Music Wake-up Alarm",
                    value = "Gentle volume ramp up",
                    onClick = { showWakeUpDialog = true }
                )
            }

            item {
                SettingsRow(
                    icon = Icons.Default.Download,
                    title = "Downloads & Offline",
                    value = "Manage",
                    onClick = onOpenDownloads
                )
            }

            item {
                SettingsSectionHeader("APPEARANCE", icon = Icons.Default.Palette)
            }

            item {
                GlassSettingsCard(onClick = { showThemeDialog = true }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.DarkMode,
                            contentDescription = null,
                            tint = colors.secondaryText,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Theme",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = colors.primaryText
                                )
                            )
                            Text(
                                text = when (currentTheme) {
                                    ThemeMode.DARK -> "Dark"
                                    ThemeMode.LIGHT -> "Light"
                                    ThemeMode.SYSTEM -> "System"
                                },
                                style = MaterialTheme.typography.bodySmall.copy(color = colors.mutedText)
                            )
                        }
                        // Inline Segmented Theme Pill [Dark | Light | System] matching Mockup
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isDark) Color(0xFF0E1218).copy(alpha = 0.72f) else colors.secondaryBackground)
                                .border(1.dp, Color.White.copy(alpha = if (isDark) 0.14f else 0.5f), RoundedCornerShape(16.dp))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                Triple(ThemeMode.DARK, Icons.Default.DarkMode, "Dark"),
                                Triple(ThemeMode.LIGHT, Icons.Default.LightMode, "Light"),
                                Triple(ThemeMode.SYSTEM, Icons.Default.Tv, "System")
                            ).forEach { (mode, iconVec, desc) ->
                                val selected = currentTheme == mode
                                Box(
                                    modifier = Modifier
                                        .size(width = 36.dp, height = 30.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) colors.primaryAccent.copy(alpha = 0.24f) else Color.Transparent)
                                        .then(
                                            if (selected) Modifier.border(
                                                1.dp,
                                                colors.primaryAccent.copy(alpha = 0.65f),
                                                RoundedCornerShape(12.dp)
                                            ) else Modifier
                                        )
                                        .clickable { onThemeChange(mode) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = iconVec,
                                        contentDescription = desc,
                                        tint = if (selected) colors.primaryAccent else colors.mutedText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SettingsRow(
                    icon = Icons.Default.Language,
                    title = "Language",
                    value = if (language == "hi") "Hindi" else "English",
                    onClick = { showLanguageDialog = true }
                )
            }

            item {
                SettingsRow(
                    icon = Icons.Default.Public,
                    title = "Music Discovery Region",
                    value = region,
                    onClick = { showRegionDialog = true }
                )
            }

            item {
                SettingsSectionHeader("DATA & PRIVACY", icon = Icons.Default.Security)
            }

            item {
                GlassSettingsCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = "Swarix AI DJ Host",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.Medium,
                                color = colors.primaryText
                            )
                        )
                        Text(
                            text = "Spotify-style spoken commentary introducing upcoming tracks",
                            style = MaterialTheme.typography.bodySmall.copy(color = colors.mutedText)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            com.example.core.ai.AiDjMode.entries.forEach { mode ->
                                val selected = aiDjMode == mode
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onAiDjModeChange(mode) }
                                        .testTag("settings_aidj_${mode.name.lowercase()}"),
                                    color = if (selected) colors.primaryAccent else colors.elevatedSurface
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = mode.displayName,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (selected) colors.mainBackground else colors.primaryText,
                                                fontSize = 11.sp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                GlassSettingsCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = if (isPersonalizationEnabled) colors.primaryAccent else colors.secondaryText,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Personalized AI Recommendations",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.primaryText
                                    )
                                )
                                Text(
                                    text = if (isPersonalizationEnabled) {
                                        "Adapts to your taste profile, likes & skips"
                                    } else {
                                        "Off • Using objective track similarity only"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = colors.mutedText
                                    )
                                )
                            }
                            Switch(
                                checked = isPersonalizationEnabled,
                                onCheckedChange = onTogglePersonalization,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = colors.primaryAccent,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = if (isDark) Color(0xFF282E3A) else colors.divider,
                                    uncheckedBorderColor = Color.White.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag("switch_personalization")
                            )
                        }

                        if (isPersonalizationEnabled) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Discovery Exploration Mix (${100 - explorationRatePct}% Relevant • $explorationRatePct% Discovery)",
                                style = MaterialTheme.typography.labelSmall.copy(color = colors.secondaryText)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    10 to "Familiar (10%)",
                                    30 to "Balanced (30%)",
                                    50 to "Explorer (50%)"
                                ).forEach { (pct, label) ->
                                    val selected = explorationRatePct == pct
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onExplorationRateChange(pct) },
                                        color = if (selected) colors.primaryAccent else colors.elevatedSurface
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (selected) colors.mainBackground else colors.primaryText,
                                                    fontSize = 11.sp
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            if (recommendationMetrics.totalImpressions > 0) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Quality: Lang ${(recommendationMetrics.languageAccuracy * 100).toInt()}% • Completion ${(recommendationMetrics.completionRate * 100).toInt()}% • Diversity ${(recommendationMetrics.artistDiversity * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = colors.primaryAccent,
                                        fontSize = 11.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsRow(
                    icon = Icons.Default.Delete,
                    title = "Clear Listening History",
                    value = "Reset stats",
                    onClick = { showClearHistoryDialog = true }
                )
            }

            item {
                SettingsRow(
                    icon = Icons.Default.Lock,
                    title = "Privacy & Security",
                    value = "",
                    onClick = {}
                )
            }
            
            item {
                SettingsSectionHeader("POWER & BATTERY")
            }

            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("battery_status_card"),
                    color = colors.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.BatteryFull,
                                contentDescription = null,
                                tint = if (isLowBattery) colors.error else colors.primaryAccent,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = "Device Battery: $batteryLevel%",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primaryText
                                    )
                                )
                                Text(
                                    text = if (isLowBattery) {
                                        "Low Battery (< 20%) • Energy saver active"
                                    } else if (isBatterySaverEngaged) {
                                        "Battery Saver active • AI throttled & haptics paused"
                                    } else {
                                        "Normal • Auto-saves below 20%"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if (isLowBattery) colors.error else colors.mutedText
                                    )
                                )
                            }
                        }

                        if (isBatterySaverEngaged) {
                            Surface(
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)),
                                color = (if (isLowBattery) colors.error else colors.primaryAccent).copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = if (isLowBattery) "LOW (<20%)" else "SAVER ACTIVE",
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        color = if (isLowBattery) colors.error else colors.primaryAccent
                                    )
                                )
                            }
                        }
                    }
                }
            }

            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onBatterySaverToggle(!batterySaverEnabled) }
                        .testTag("row_battery_saver"),
                    color = colors.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.BatteryFull,
                                contentDescription = null,
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "Battery Saver",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.primaryText
                                    )
                                )
                                Text(
                                    text = if (isBatterySaverEngaged) {
                                        if (batterySaverEnabled) "Active (manual toggle) • AI metadata throttled & haptics paused"
                                        else if (isLowBattery) "Auto-active (< 20% battery) • AI & haptics paused"
                                        else "Active (System Power Saver) • AI & haptics paused"
                                    } else {
                                        "Off • Automatically throttles AI & haptics below 20%"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = colors.mutedText
                                    )
                                )
                            }
                        }
                        Switch(
                            checked = batterySaverEnabled,
                            onCheckedChange = { onBatterySaverToggle(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = colors.mainBackground,
                                checkedTrackColor = colors.primaryAccent,
                                uncheckedThumbColor = colors.mutedText,
                                uncheckedTrackColor = colors.elevatedSurface
                            ),
                            modifier = Modifier.testTag("switch_battery_saver")
                        )
                    }
                }
            }

            item {
                SettingsRow(
                    icon = Icons.Default.Download,
                    title = "Offline Mode",
                    value = if (offlineModeEnabled) "On" else "Off",
                    onClick = { onOfflineModeToggle(!offlineModeEnabled) }
                )
            }

            item {
                SettingsSectionHeader("VOICE ASSISTANT")
            }

            item {
                SettingsRow(
                    icon = Icons.Default.GraphicEq,
                    title = "Voice Command History",
                    value = "${voiceCommandHistory.size} items",
                    onClick = { showVoiceHistoryDialog = true }
                )
            }

            item {
                SettingsSectionHeader("MEDIA3 PLAYBACK HEALTH & DIAGNOSTICS")
            }

            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("playback_health_status_card"),
                    color = colors.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Audio Engine Connection",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryText
                                )
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = colors.primaryAccent.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    text = playbackHealthStatus,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = colors.primaryAccent,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Text(
                            text = "Auto-Recoveries Executed: $playbackRecoveryCount",
                            style = MaterialTheme.typography.bodySmall.copy(color = colors.secondaryText)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onResetPlayer,
                                colors = ButtonDefaults.buttonColors(containerColor = colors.secondaryAccent),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_reset_player")
                            ) {
                                Text("Reset Player", color = colors.mainBackground, fontWeight = FontWeight.Bold)
                            }
                            androidx.compose.material3.OutlinedButton(
                                onClick = onOpenDiagnostics,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("btn_open_diagnostics")
                            ) {
                                Text("View Diagnostics", color = colors.primaryText)
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionHeader("ABOUT")
            }

            item {
                SettingsRow(
                    icon = Icons.Default.Person,
                    title = "Maintainer & Developer",
                    value = "Ritik Kumar ↗",
                    onClick = {
                        uriHandler.openUri("https://ritikkumarai.vercel.app/")
                    }
                )
            }

            item {
                SettingsRow(
                    icon = Icons.Default.SystemUpdate,
                    title = "Check for Updates",
                    value = "v${BuildConfig.VERSION_NAME}",
                    onClick = onCheckForUpdates
                )
            }

            item {
                SettingsRow(
                    icon = Icons.Default.Info,
                    title = "About Swarix",
                    value = "v${BuildConfig.VERSION_NAME}",
                    onClick = { showAboutDialog = true }
                )
            }
        }
        }
    }
}

@Composable
fun GlassSettingsCard(
    modifier: Modifier = Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LocalSwarixColors.current
    val isDark = colors.mainBackground.luminance() < 0.5f
    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = Brush.verticalGradient(
        colors = if (isDark) {
            listOf(
                Color(0xFF1F2531).copy(alpha = 0.78f),
                Color(0xFF12161E).copy(alpha = 0.88f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.94f),
                colors.surface.copy(alpha = 0.92f)
            )
        }
    )
    val borderBrush = Brush.verticalGradient(
        colors = if (isDark) {
            listOf(
                Color.White.copy(alpha = 0.22f),
                colors.primaryAccent.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.05f)
            )
        } else {
            listOf(
                Color.White,
                colors.divider.copy(alpha = 0.65f)
            )
        }
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderBrush)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgBrush),
            content = content
        )
    }
}

@Composable
fun SettingsSectionHeader(
    title: String,
    icon: ImageVector? = null
) {
    val colors = LocalSwarixColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp, start = 4.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primaryAccent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                color = colors.primaryAccent,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
        )
    }
}

@Composable
fun SettingsRow(
    icon: ImageVector,
    title: String,
    value: String = "",
    onClick: () -> Unit
) {
    val colors = LocalSwarixColors.current

    GlassSettingsCard(
        modifier = Modifier.testTag("setting_${title.take(10).lowercase()}"),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.secondaryText,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        color = colors.primaryText
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (value.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = colors.mutedText,
                            fontSize = 13.sp
                        ),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.mutedText,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun VoiceHelpCategory(
    title: String,
    commands: List<String>
) {
    val colors = LocalSwarixColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.elevatedSurface.copy(alpha = 0.5f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(
                color = colors.primaryAccent,
                fontWeight = FontWeight.Bold
            )
        )
        commands.forEach { cmd ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = "• ",
                    style = MaterialTheme.typography.bodyMedium.copy(color = colors.secondaryAccent)
                )
                Text(
                    text = cmd,
                    style = MaterialTheme.typography.bodyMedium.copy(color = colors.primaryText)
                )
            }
        }
    }
}
