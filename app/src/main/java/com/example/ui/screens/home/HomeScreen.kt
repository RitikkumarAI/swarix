package com.example.ui.screens.home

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.model.Artist
import com.example.core.model.FriendActivity
import com.example.core.model.Playlist
import com.example.core.model.Song
import com.example.core.smartplaylist.DailyMix
import com.example.core.voice.VoiceSearchEngine
import com.example.ui.components.ArtistSpotlightSection
import com.example.ui.components.DailyMixesSection
import com.example.ui.components.FriendActivityTray
import com.example.ui.components.SongRowItem
import com.example.ui.components.TrendInsightsCard
import com.example.ui.components.VoiceSearchDialog
import com.example.ui.components.bouncyClick
import com.example.ui.theme.LocalSwarixColors

/**
 * Exact Home Screen matching Swarix UI Reference Images (Dark & Light).
 * Features:
 * - App Header with Swarix brand logo, notifications bell, and profile avatar
 * - Quick Search Bar shortcut with Mic icon
 * - Top Filter Chips: Music, Podcasts, Radio, Mood
 * - Hero Featured Card ("Good Evening Ritik / Let the music set the mood" with 4K Hi-Res Audio tag)
 * - Spotify-style Friend Activity Tray
 * - For Your Mood carousel
 * - AI-Driven Daily Mixes Smart Playlists
 * - Recently Played tracklist
 * - Popular Artists circular avatars
 * - Made for You playlists
 */
import androidx.compose.material.icons.filled.Sync

// ...

@Composable
fun HomeScreen(
    allSongs: List<Song>,
    recentlyPlayed: List<Song>,
    playlists: List<Playlist>,
    topArtists: List<Artist>,
    friendActivity: List<FriendActivity>,
    currentPlayingSong: Song?,
    isPlaying: Boolean,
    onSongClick: (Song) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onFriendClick: (FriendActivity) -> Unit,
    onArtistSpotlightClick: (String, String) -> Unit,
    onOpenStats: () -> Unit,
    onArtistClick: (String) -> Unit,
    onMoodClick: (String) -> Unit,
    onFavoriteToggle: (Song) -> Unit,
    onNotificationsClick: () -> Unit,
    onJoinSyncSession: () -> Unit,
    onSearchShortcutClick: (() -> Unit)? = null,
    onVoiceClick: (() -> Unit)? = null,
    dailyMixes: List<DailyMix> = emptyList(),
    onDailyMixClick: (DailyMix) -> Unit = {},
    onPlayDailyMix: (DailyMix) -> Unit = {},
    onRegenerateDailyMixes: () -> Unit = {},
    recommendedForYou: List<Song> = emptyList(),
    onRefreshRecommendations: (() -> Unit)? = null,
    timeAwareDaylist: DailyMix? = null,
    onPlayDaylist: ((DailyMix) -> Unit)? = null,
    onRescanLibrary: (() -> Unit)? = null,
    userName: String = "Ritik Kumar",
    userAvatar: String = "https://images.unsplash.com/photo-1535713875002-d1d0cf377fde?w=200&auto=format&fit=crop&q=80",
    onProfileClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalSwarixColors.current
    var selectedCategoryTab by remember { mutableStateOf("Music") }
    var showVoiceDialog by remember { mutableStateOf(false) }
    val categories = listOf("Music", "Podcasts", "Radio", "Mood")

    val popularArtists = remember {
        listOf(
            Artist("Arijit Singh", 58, ""),
            Artist("Diljit Dosanjh", 32, ""),
            Artist("Sidhu Moose Wala", 44, ""),
            Artist("Shreya Ghoshal", 42, ""),
            Artist("Pritam", 35, ""),
            Artist("Sonu Nigam", 40, ""),
            Artist("AP Dhillon", 22, ""),
            Artist("Badshah", 30, ""),
            Artist("Jubin Nautiyal", 28, ""),
            Artist("Neha Kakkar", 25, ""),
            Artist("Atif Aslam", 35, ""),
            Artist("Taylor Swift", 45, ""),
            Artist("Ed Sheeran", 38, ""),
            Artist("The Weeknd", 34, ""),
            Artist("Bruno Mars", 30, "")
        )
    }

    val moodCards = remember {
        listOf(
            Triple("Happy", "Party, Dance & Feel-Good", "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=500&auto=format&fit=crop&q=80"),
            Triple("Sad", "Heartbreak & Emotional Hits", "https://images.unsplash.com/photo-1518495973542-4542c06a5843?w=500&auto=format&fit=crop&q=80"),
            Triple("Love", "Romantic Duets & Classics", "https://images.unsplash.com/photo-1516589178581-6cd7833ae3b2?w=500&auto=format&fit=crop&q=80"),
            Triple("Focus", "Lo-Fi, Study & Instrumental", "https://images.unsplash.com/photo-1434030216411-0b793f4b4173?w=500&auto=format&fit=crop&q=80")
        )
    }

    val offlineSongs = remember(allSongs) { allSongs.filter { it.isLocal } }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.mainBackground)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp)
    ) {
        // App Header with Branding, Notification Bell, and Profile Avatar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.example.ui.components.SwarixLogoMark(
                        size = 32.dp,
                        enableGlow = false
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Swarix",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText,
                            letterSpacing = 0.5.sp
                        )
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(onClick = onJoinSyncSession) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Sync Session",
                            tint = colors.primaryAccent
                        )
                    }

                    BadgedBox(
                        badge = { Badge { Text("2") } }
                    ) {
                        IconButton(onClick = onNotificationsClick) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = "Notifications",
                                tint = colors.primaryText
                            )
                        }
                    }

                    // Profile Avatar (User Chosen Avatar)
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.elevatedSurface)
                            .border(1.5.dp, colors.primaryAccent, CircleShape)
                            .clickable { onProfileClick?.invoke() }
                    ) {
                        AsyncImage(
                            model = userAvatar,
                            contentDescription = "Profile",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        // Quick Search Bar Shortcut
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable { onSearchShortcutClick?.invoke() }
                    .testTag("home_quick_search_bar"),
                color = colors.surface,
                shape = RoundedCornerShape(24.dp),
                border = androidx.compose.foundation.BorderStroke(
                    width = 1.dp,
                    brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.14f),
                            colors.divider.copy(alpha = 0.65f)
                        )
                    )
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = colors.mutedText,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Search songs, artists, albums...",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = colors.mutedText
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = "Voice search",
                        tint = colors.mutedText,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { (onVoiceClick ?: onSearchShortcutClick)?.invoke() }
                            .padding(2.dp)
                    )
                }
            }
        }


        // Category Filter Chips (All, Music, Podcasts, Offline) in Champagne Gold Pill style
        item {
            val spotifyFilters = listOf("All", "Music", "Podcasts", "Offline")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                spotifyFilters.forEach { tab ->
                    val isSelected = tab == selectedCategoryTab || (selectedCategoryTab !in spotifyFilters && tab == "All")
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedCategoryTab = tab },
                        label = {
                            Text(
                                text = tab,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primaryAccent,
                            selectedLabelColor = Color(0xFF111317),
                            containerColor = colors.surface,
                            labelColor = colors.primaryText
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = if (isSelected) colors.primaryAccent else Color.White.copy(alpha = 0.10f)
                        ),
                        shape = RoundedCornerShape(20.dp)
                    )
                }
            }
        }

        // Offline Mode Banner when "Offline" tab is selected
        if (selectedCategoryTab == "Offline") {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF1B2E23),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1ED760).copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1ED760)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Offline Mode Enabled",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                )
                                Text(
                                    text = "Playing without internet • ${offlineSongs.size} offline tracks available",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = colors.primaryAccent
                                    )
                                )
                            }
                        }
                        if (onRescanLibrary != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { onRescanLibrary() },
                                color = colors.primaryAccent,
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Text(
                                    text = "Scan Phone Storage for Music",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = Color(0xFF111317),
                                        fontWeight = FontWeight.Bold
                                    ),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2-Column Quick Access Grid (Obsidian Glass tiles with Coil thumbnail downsampling)
        item {
            val quickItems = remember(recentlyPlayed, allSongs, selectedCategoryTab) {
                val pool = if (selectedCategoryTab == "Offline") {
                    allSongs.filter { it.isLocal }
                } else if (recentlyPlayed.isNotEmpty()) {
                    recentlyPlayed
                } else {
                    allSongs
                }
                pool.take(8)
            }
            val quickRows = remember(quickItems) { quickItems.chunked(2) }
            val imageContext = androidx.compose.ui.platform.LocalContext.current

            if (quickRows.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickRows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { itemSong ->
                                val thumbUrl = itemSong.artworkUri.ifBlank {
                                    "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=200&auto=format&fit=crop&q=80"
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(56.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSongClick(itemSong) }
                                        .testTag("quick_item_${itemSong.id}"),
                                    color = colors.surface,
                                    shape = RoundedCornerShape(10.dp),
                                    border = androidx.compose.foundation.BorderStroke(
                                        0.75.dp,
                                        Color.White.copy(alpha = 0.08f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AsyncImage(
                                            model = remember(thumbUrl) {
                                                coil.request.ImageRequest.Builder(imageContext)
                                                    .data(thumbUrl)
                                                    .size(168, 168)
                                                    .crossfade(false)
                                                    .build()
                                            },
                                            contentDescription = itemSong.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = itemSong.title,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primaryText,
                                                fontSize = 12.sp
                                            ),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp)
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        if (selectedCategoryTab == "Offline") {
            item {
                Spacer(modifier = Modifier.height(14.dp))
                SectionTitle(title = "Device Storage Songs (${offlineSongs.size})", onSeeAllClick = null)
            }
            if (offlineSongs.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No Local Audio Files Found",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Download or copy MP3 songs to your phone, then tap 'Scan Phone Storage for Music' above.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = colors.secondaryText,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        )
                    }
                }
            } else {
                items(offlineSongs, key = { "home_offline_${it.id}" }) { song ->
                    SongRowItem(
                        song = song,
                        isPlaying = song.id == currentPlayingSong?.id && isPlaying,
                        onSongClick = { onSongClick(song) },
                        onFavoriteToggle = { onFavoriteToggle(song) }
                    )
                }
            }
        } else {
            // Section: It's New Music Friday! (Horizontal Scroll Cards like Spotify Image 1)
            item {
                Spacer(modifier = Modifier.height(14.dp))
                SectionTitle(title = "It's New Music Friday!", onSeeAllClick = {})
            }

        item {
            val newMusicList = remember(allSongs) {
                if (allSongs.isNotEmpty()) allSongs.sortedByDescending { it.dateAdded }.take(8) else emptyList()
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(newMusicList, key = { "new_${it.id}" }) { song ->
                    Column(
                        modifier = Modifier
                            .width(148.dp)
                            .bouncyClick { onSongClick(song) }
                            .testTag("new_friday_${song.id}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(148.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                        ) {
                            AsyncImage(
                                model = song.artworkUri,
                                contentDescription = song.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            // Spotify logo badge top-left
                            Box(
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.6f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Equalizer,
                                    contentDescription = null,
                                    tint = Color(0xFF1ED760),
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = colors.secondaryText
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Section: Jump Back In / Recently Played
        item {
            Spacer(modifier = Modifier.height(18.dp))
            SectionTitle(title = "Jump Back In", onSeeAllClick = {})
        }

        item {
            val jumpBackList = remember(recentlyPlayed, allSongs) {
                val list = if (recentlyPlayed.isNotEmpty()) recentlyPlayed else allSongs
                list.take(10)
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(jumpBackList, key = { "jump_${it.id}" }) { song ->
                    Column(
                        modifier = Modifier
                            .width(136.dp)
                            .bouncyClick { onSongClick(song) }
                            .testTag("jump_back_${song.id}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(136.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                        ) {
                            AsyncImage(
                                model = song.artworkUri,
                                contentDescription = song.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Song • ${song.artist}",
                            style = MaterialTheme.typography.bodySmall.copy(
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

        // Spotify-style Time-Aware Daylist Banner
        if (timeAwareDaylist != null && timeAwareDaylist.songs.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .bouncyClick { onPlayDaylist?.invoke(timeAwareDaylist) }
                        .testTag("home_daylist_banner"),
                    color = colors.elevatedSurface
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color(0xFF1ED760).copy(alpha = 0.22f),
                                        colors.primaryAccent.copy(alpha = 0.16f)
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
                                    text = "TODAY'S AI DAYLIST • ${timeAwareDaylist.moodTag.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color(0xFF1ED760),
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                )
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
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1ED760)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Play Daylist",
                                    tint = Color.Black,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section: Personalized "Because You Listened To / Picked For You" Recommendations
        if (recommendedForYou.isNotEmpty()) {
            val tasteAnchor = recentlyPlayed.firstOrNull()
            item {
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (tasteAnchor != null) "Because you played ${tasteAnchor.artist}" else "Picked For You",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (tasteAnchor != null)
                                "Two-Tower & BaRT mix inspired by '${tasteAnchor.title}'"
                            else
                                "Tailored to your taste, language & mood flow",
                            style = MaterialTheme.typography.labelSmall.copy(
                                color = colors.secondaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (onRefreshRecommendations != null) {
                        IconButton(
                            onClick = onRefreshRecommendations,
                            modifier = Modifier.testTag("home_refresh_recommendations")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh Recommendations",
                                tint = colors.primaryAccent
                            )
                        }
                    }
                }
            }

            item {
                val anchorVec = remember(tasteAnchor?.id) {
                    tasteAnchor?.let { com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(it) }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(recommendedForYou.take(10), key = { "rec_${it.id}" }) { song ->
                        val matchPct = remember(song.id, tasteAnchor?.id) {
                            if (anchorVec != null) {
                                val candVec = com.example.core.recommendation.SpotifyTwoTowerModel.encodeItemEmbedding(song)
                                val dot = com.example.core.recommendation.SpotifyTwoTowerModel.cosineDot(anchorVec, candVec)
                                (dot * 100.0).toInt().coerceIn(72, 99)
                            } else {
                                92
                            }
                        }
                        Column(
                            modifier = Modifier
                                .width(142.dp)
                                .bouncyClick { onSongClick(song) }
                                .testTag("home_recommended_${song.id}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(142.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surface)
                            ) {
                                AsyncImage(
                                    model = song.artworkUri,
                                    contentDescription = song.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color.Black.copy(alpha = 0.72f)
                                ) {
                                    Text(
                                        text = "${matchPct}% Match",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            color = Color(0xFF1ED760),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        ),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(6.dp)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(colors.primaryAccent.copy(alpha = 0.9f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Play",
                                        tint = colors.mainBackground,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryText
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${song.artist} • ${song.mood.ifBlank { song.genre }}",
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
        }

        // Artist Spotlight
        item {
            ArtistSpotlightSection(
                artists = topArtists,
                onArtistClick = onArtistSpotlightClick
            )
        }

        // Spotify-style Social Friend Activity Tray
        item {
            FriendActivityTray(
                friends = friendActivity,
                onFriendClick = onFriendClick
            )
        }

        // Spotify-style Listening Stats Summary Banner
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .bouncyClick(onClick = onOpenStats)
                    .testTag("home_stats_banner"),
                color = colors.elevatedSurface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(colors.primaryAccent.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "📊",
                            fontSize = 20.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Your Listening Analytics",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText
                            )
                        )
                        Text(
                            text = "Explore top genres, artists & playback history",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = colors.secondaryText
                            )
                        )
                    }
                    Text(
                        text = "View",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryAccent
                        )
                    )
                }
            }
        }

        // For Your Mood
        item {
            SectionTitle(title = "For Your Mood", onSeeAllClick = { onMoodClick("Chill") })
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(moodCards, key = { it.first }) { (title, subtitle, img) ->
                    Surface(
                        modifier = Modifier
                            .width(140.dp)
                            .height(140.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .bouncyClick { onMoodClick(title) }
                            .testTag("mood_card_${title.lowercase()}"),
                        color = colors.elevatedSurface
                    ) {
                        Box {
                            AsyncImage(
                                model = img,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.85f)
                                            )
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = Color.White.copy(alpha = 0.75f)
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Spotify-style AI Daily Mixes Smart Playlists
        if (dailyMixes.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(18.dp))
                DailyMixesSection(
                    dailyMixes = dailyMixes,
                    onMixClick = onDailyMixClick,
                    onPlayMix = onPlayDailyMix,
                    onRegenerateClick = onRegenerateDailyMixes
                )
            }
        }

        // Recently Played
        item {
            Spacer(modifier = Modifier.height(16.dp))
            SectionTitle(title = "Recently Played", onSeeAllClick = {})
        }

        val displayRecent = if (recentlyPlayed.isNotEmpty()) recentlyPlayed else allSongs.take(4)
        items(displayRecent, key = { "home_recent_${it.id}" }) { song ->
            SongRowItem(
                song = song,
                isPlaying = song.id == currentPlayingSong?.id && isPlaying,
                onSongClick = { onSongClick(song) },
                onFavoriteToggle = { onFavoriteToggle(song) }
            )
        }

        // Popular Artists
        item {
            Spacer(modifier = Modifier.height(16.dp))
            SectionTitle(title = "Popular Artists", onSeeAllClick = {})
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(popularArtists, key = { "home_artist_${it.name}" }) { artist ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(86.dp)
                            .bouncyClick {
                                val resolved = com.example.data.remote.JioSaavnService.getCachedArtistPortrait(artist.name)
                                onArtistSpotlightClick(artist.name, resolved.ifBlank { artist.artworkUri })
                            }
                            .testTag("artist_${artist.name.lowercase()}")
                    ) {
                        com.example.ui.components.ArtistAvatarCircle(
                            artistName = artist.name,
                            initialArtwork = artist.artworkUri,
                            size = 78.dp,
                            borderColor = colors.divider
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Artist",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = colors.secondaryText,
                                fontSize = 11.sp
                            )
                        )
                    }
                }
            }
        }

        // Recommended Playlists
        item {
            Spacer(modifier = Modifier.height(16.dp))
            SectionTitle(title = "Made for You", onSeeAllClick = {})
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(playlists, key = { "home_pl_${it.id}" }) { playlist ->
                    Surface(
                        modifier = Modifier
                            .width(150.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .bouncyClick { onPlaylistClick(playlist) }
                            .testTag("playlist_card_${playlist.id}"),
                        color = colors.elevatedSurface
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .background(colors.surface)
                            ) {
                                if (playlist.coverUri.isNotEmpty()) {
                                    AsyncImage(
                                        model = playlist.coverUri,
                                        contentDescription = playlist.name,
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
                                        Text(
                                            text = playlist.name.take(1),
                                            style = MaterialTheme.typography.displayMedium.copy(
                                                color = colors.mainBackground,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primaryText
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = playlist.description.ifEmpty { "Curated by Swarix" },
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = colors.secondaryText
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }

    if (showVoiceDialog) {
        VoiceSearchDialog(
            onDismiss = { showVoiceDialog = false },
            onVoiceResult = { spokenQuery ->
                showVoiceDialog = false
                val result = VoiceSearchEngine.processVoiceQuery(spokenQuery, allSongs)
                if (result.matchedSongs.isNotEmpty()) {
                    onSongClick(result.matchedSongs.first())
                } else {
                    onSearchShortcutClick?.invoke()
                }
            }
        )
    }
}

@Composable
fun SectionTitle(
    title: String,
    onSeeAllClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalSwarixColors.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                color = colors.primaryText
            )
        )
        if (onSeeAllClick != null) {
            Text(
                text = "See all",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primaryAccent
                ),
                modifier = Modifier.clickable(onClick = onSeeAllClick)
            )
        }
    }
}
