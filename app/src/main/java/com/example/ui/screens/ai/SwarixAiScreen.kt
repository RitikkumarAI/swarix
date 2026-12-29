package com.example.ui.screens.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ai.AiBlendMode
import com.example.core.ai.AiDjMode
import com.example.core.ai.SwarixAiOrchestrator
import com.example.core.model.Song
import com.example.core.smartplaylist.DailyMix
import com.example.core.smartplaylist.SmartPlaylistGenerator
import com.example.ui.MainViewModel.AiChatMessageState
import com.example.ui.components.SongRowItem
import com.example.ui.components.VoiceSearchDialog
import com.example.ui.theme.LocalSwarixColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SwarixAiScreen(
    catalogSongs: List<Song>,
    currentPlayingSong: Song?,
    isPlaying: Boolean,
    onPlayPlaylist: (List<Song>) -> Unit,
    onSongClick: (Song) -> Unit,
    onSavePlaylist: (title: String, songs: List<Song>) -> Unit,
    modifier: Modifier = Modifier,
    chatMessages: List<AiChatMessageState>? = null,
    isProcessing: Boolean = false,
    selectedBlendMode: AiBlendMode = AiBlendMode.AUTO,
    aiDjMode: AiDjMode = AiDjMode.OFF,
    aiDjCommentary: String? = null,
    timeAwareDaylist: DailyMix? = null,
    onSelectBlendMode: (AiBlendMode) -> Unit = {},
    onCycleAiDjMode: () -> Unit = {},
    onSendPrompt: ((String, AiBlendMode) -> Unit)? = null,
    onQueueNextPlaylist: (List<Song>) -> Unit = {},
    onRemoveSongFromMessage: (messageId: String, songId: String) -> Unit = { _, _ -> },
    onPlayDaylist: ((DailyMix) -> Unit)? = null
) {
    val colors = LocalSwarixColors.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var inputText by remember { mutableStateOf("") }
    var showVoiceDialog by remember { mutableStateOf(false) }

    // Local fallback message state so standalone previews/tests without ViewModel still work seamlessly
    var localMessages by remember {
        mutableStateOf(
            listOf(
                AiChatMessageState(
                    senderIsUser = false,
                    text = "Hi! Ask Swarix AI for Recommended, Similar, or Familiar playlists, online singers, lyrics, EQ, or Queue actions."
                )
            )
        )
    }
    var localBlendMode by remember { mutableStateOf(selectedBlendMode) }
    val activeMessages = chatMessages ?: localMessages
    val activeBlendMode = if (chatMessages != null) selectedBlendMode else localBlendMode

    val currentHour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val activityCards = remember(currentHour) {
        SmartPlaylistGenerator.getOneTapActivityPrompts(currentHour)
    }

    val promptSuggestions = remember {
        listOf(
            "Make a playlist for late night drive",
            "Suggest 50/50 familiar + similar Bollywood mix",
            "Masoom Sharma jaise Haryanvi gym songs",
            "Who sang this song & show similar tracks",
            "Queue 6 similar songs up next",
            "Apply Bass Boost EQ"
        )
    }

    fun submitPrompt(raw: String, modeOverride: AiBlendMode? = null) {
        val clean = raw.trim()
        if (clean.isBlank()) return
        val modeToUse = modeOverride ?: activeBlendMode
        inputText = ""

        if (onSendPrompt != null) {
            onSendPrompt(clean, modeToUse)
            return
        }

        // Fallback offline local orchestrator execution when hosted standalone
        localMessages = localMessages + AiChatMessageState(senderIsUser = true, text = clean)
        coroutineScope.launch {
            val response = withContext(Dispatchers.Default) {
                SwarixAiOrchestrator.processTurn(
                    prompt = clean,
                    explicitBlendMode = modeToUse,
                    localCatalog = catalogSongs,
                    currentSong = currentPlayingSong,
                    recentlyPlayed = listOfNotNull(currentPlayingSong),
                    favoriteSongs = catalogSongs.filter { it.isFavorite },
                    userProfile = null,
                    previousPlaylist = emptyList(),
                    previousTitle = null
                )
            }
            localMessages = localMessages + AiChatMessageState(
                senderIsUser = false,
                text = response.replyText,
                curatedTracks = response.curatedTracks,
                suggestedPlaylistTitle = response.playlistTitle,
                actionLabel = response.actionLabel,
                isLoreAnswer = response.isLoreAnswer
            )
        }
    }

    LaunchedEffect(activeMessages.size, isProcessing) {
        if (activeMessages.isNotEmpty()) {
            listState.animateScrollToItem((activeMessages.size + 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.mainBackground)
            .systemBarsPadding()
    ) {
        // AI Header with Logo + AI DJ Host Mode Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.example.ui.components.SwarixLogoMark(
                    size = 44.dp,
                    enableGlow = true
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Swarix AI Copilot",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText
                        )
                    )
                    Text(
                        text = "Recommended • Similar • Familiar",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = colors.primaryAccent
                        )
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onCycleAiDjMode() }
                    .testTag("ai_dj_toggle_pill"),
                color = if (aiDjMode != AiDjMode.OFF) colors.primaryAccent else colors.elevatedSurface,
                border = BorderStroke(
                    1.dp,
                    if (aiDjMode != AiDjMode.OFF) colors.primaryAccent else colors.divider
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.RecordVoiceOver,
                        contentDescription = "AI DJ Host Mode",
                        tint = if (aiDjMode != AiDjMode.OFF) colors.mainBackground else colors.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "DJ: ${aiDjMode.displayName}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            color = if (aiDjMode != AiDjMode.OFF) colors.mainBackground else colors.primaryText
                        )
                    )
                }
            }
        }

        // Live AI DJ Spoken Commentary Ticker when active
        if (!aiDjCommentary.isNullOrBlank() && aiDjMode != AiDjMode.OFF) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = colors.primaryAccent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = aiDjCommentary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = colors.primaryText,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Today's Time-Aware Daylist AI Banner
            if (timeAwareDaylist != null && timeAwareDaylist.songs.isNotEmpty()) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onPlayDaylist?.invoke(timeAwareDaylist) }
                            .testTag("ai_time_daylist_card"),
                        color = colors.elevatedSurface
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            colors.primaryAccent.copy(alpha = 0.20f),
                                            Color(0xFF1ED760).copy(alpha = 0.10f)
                                        )
                                    )
                                )
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "DAYLIST FOR NOW • ${timeAwareDaylist.moodTag.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color(0xFF1ED760),
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.8.sp
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = timeAwareDaylist.title,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primaryText
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${timeAwareDaylist.subtitle} • ${timeAwareDaylist.songs.size} tracks",
                                        style = MaterialTheme.typography.bodySmall.copy(color = colors.secondaryText),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(colors.primaryAccent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Play Daylist",
                                        tint = colors.mainBackground,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // One-Tap Smart Activity Cards + Prompt Suggestions
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Instant AI Modes",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = colors.mutedText,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(activityCards, key = { it.id }) { card ->
                            Surface(
                                modifier = Modifier
                                    .width(146.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { submitPrompt(card.prompt) }
                                    .testTag("ai_activity_${card.id}"),
                                color = colors.elevatedSurface,
                                border = BorderStroke(1.dp, colors.divider.copy(alpha = 0.5f))
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(text = card.emoji, fontSize = 18.sp)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = card.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primaryText
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = card.subtitle,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = colors.secondaryText,
                                            fontSize = 11.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    promptSuggestions.chunked(2).forEach { rowPrompts ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPrompts.forEach { prompt ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { submitPrompt(prompt) }
                                        .testTag("ai_prompt_${prompt.take(10).lowercase()}"),
                                    color = colors.surface,
                                    border = BorderStroke(1.dp, colors.divider.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = colors.primaryText,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Conversational Chat & Interactive Playlists
            items(activeMessages, key = { it.id }) { msg ->
                val isLastAiWithPlaylist = !msg.senderIsUser &&
                    msg.curatedTracks.isNotEmpty() &&
                    msg.id == activeMessages.lastOrNull { !it.senderIsUser && it.curatedTracks.isNotEmpty() }?.id

                if (msg.senderIsUser) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)),
                            color = colors.primaryAccent
                        ) {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.mainBackground,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Surface(
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)),
                            color = colors.elevatedSurface
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                if (!msg.actionLabel.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFF1ED760).copy(alpha = 0.16f),
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    ) {
                                        Text(
                                            text = "✓ ${msg.actionLabel}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                color = Color(0xFF1ED760),
                                                fontWeight = FontWeight.Bold
                                            ),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = colors.primaryText
                                    )
                                )

                                if (msg.curatedTracks.isNotEmpty()) {
                                    val songsList = msg.curatedTracks.map { it.song }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "${msg.suggestedPlaylistTitle} (${songsList.size})",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primaryAccent
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))

                                    msg.curatedTracks.forEach { curated ->
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(modifier = Modifier.weight(1f)) {
                                                    SongRowItem(
                                                        song = curated.song,
                                                        isPlaying = curated.song.id == currentPlayingSong?.id && isPlaying,
                                                        onSongClick = { onSongClick(curated.song) }
                                                    )
                                                }
                                                if (chatMessages != null && msg.curatedTracks.size > 1) {
                                                    IconButton(
                                                        onClick = { onRemoveSongFromMessage(msg.id, curated.song.id) },
                                                        modifier = Modifier.size(30.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Clear,
                                                            contentDescription = "Remove from AI mix",
                                                            tint = colors.mutedText,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "${curated.modeTag.badge} ${curated.reasonBadge}",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    color = colors.primaryAccent,
                                                    fontSize = 11.sp
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(start = 76.dp, bottom = 4.dp)
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        ElevatedButton(
                                            onClick = { onPlayPlaylist(songsList) },
                                            colors = ButtonDefaults.elevatedButtonColors(
                                                containerColor = colors.primaryAccent,
                                                contentColor = colors.mainBackground
                                            ),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text("Play All")
                                        }

                                        ElevatedButton(
                                            onClick = { onQueueNextPlaylist(songsList) },
                                            colors = ButtonDefaults.elevatedButtonColors(
                                                containerColor = colors.surface,
                                                contentColor = colors.primaryText
                                            ),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text("Queue Next")
                                        }

                                        ElevatedButton(
                                            onClick = {
                                                onSavePlaylist(msg.suggestedPlaylistTitle, songsList)
                                            },
                                            colors = ButtonDefaults.elevatedButtonColors(
                                                containerColor = colors.surface,
                                                contentColor = colors.primaryText
                                            ),
                                            shape = RoundedCornerShape(16.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text("Save Playlist")
                                        }
                                    }

                                    // Follow-up Playlist Refinement Chips
                                    if (isLastAiWithPlaylist) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            listOf(
                                                "+ 5 More" to "Add 5 more songs to this playlist",
                                                "More Familiar" to "Add more familiar favorite songs",
                                                "Make Slower" to "Make this playlist slower and softer",
                                                "Energy Boost" to "Make this playlist faster high energy"
                                            ).forEach { (chipLabel, refinePrompt) ->
                                                Surface(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable { submitPrompt(refinePrompt) },
                                                    color = colors.primaryAccent.copy(alpha = 0.14f)
                                                ) {
                                                    Text(
                                                        text = chipLabel,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            color = colors.primaryAccent,
                                                            fontWeight = FontWeight.SemiBold
                                                        ),
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isProcessing) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = colors.primaryAccent,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = "Curating Recommended, Similar & Familiar tracks...",
                            style = MaterialTheme.typography.bodySmall.copy(color = colors.secondaryText)
                        )
                    }
                }
            }
        }

        // 4-Mode AI Blend Selector Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiBlendMode.entries.forEach { mode ->
                val isSelected = activeBlendMode == mode
                FilterChip(
                    selected = isSelected,
                    onClick = {
                        localBlendMode = mode
                        onSelectBlendMode(mode)
                    },
                    label = {
                        Text(
                            text = "${mode.badge} ${mode.label}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.primaryAccent,
                        selectedLabelColor = colors.mainBackground,
                        containerColor = colors.surface,
                        labelColor = colors.primaryText
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = if (isSelected) colors.primaryAccent else colors.divider
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("ai_blend_mode_${mode.name.lowercase()}")
                )
            }
        }

        // Input Box
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_input_field"),
                placeholder = {
                    Text(
                        "कोई गाना, मूड, लिरिक्स या 'playlist banao' बोलें...",
                        color = colors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.elevatedSurface,
                    unfocusedContainerColor = colors.surface,
                    focusedBorderColor = colors.primaryAccent,
                    unfocusedBorderColor = colors.divider,
                    focusedTextColor = colors.primaryText,
                    unfocusedTextColor = colors.primaryText
                ),
                singleLine = true
            )

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = { showVoiceDialog = true },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.elevatedSurface)
                    .testTag("ai_voice_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = "Voice Input",
                    tint = colors.primaryAccent,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            IconButton(
                onClick = { submitPrompt(inputText) },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(colors.primaryAccent)
                    .testTag("ai_send_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = colors.mainBackground,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    if (showVoiceDialog) {
        VoiceSearchDialog(
            onDismiss = { showVoiceDialog = false },
            onVoiceResult = { spokenQuery ->
                showVoiceDialog = false
                submitPrompt(spokenQuery)
            }
        )
    }
}
