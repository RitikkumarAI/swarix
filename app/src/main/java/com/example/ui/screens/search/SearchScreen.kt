package com.example.ui.screens.search

import com.example.core.recommendation.SmartRecommendationEngine
import com.example.core.recommendation.RecommendationFilter
import com.example.core.search.ElasticVectorHit
import com.example.core.search.ElasticVectorSearchResponse
import com.example.core.search.SearchMatchKind
import com.example.core.search.SwarixElasticVectorSearchEngine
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.model.Artist
import com.example.core.model.Playlist
import com.example.core.model.Song
import com.example.core.recommendation.UserTasteProfile
import com.example.core.voice.VoiceSearchEngine
import com.example.core.voice.VoiceSearchResult
import com.example.ui.components.ArtistAvatarCircle
import com.example.ui.components.SongRowItem
import com.example.ui.components.VoiceSearchDialog
import com.example.ui.components.bouncyClick
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentPurple
import com.example.ui.theme.AccentRose
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.LocalSwarixColors

data class MoodCategory(val name: String, val emoji: String, val color: Color)

@Composable
fun SearchScreen(
    allSongs: List<Song>,
    currentPlayingSong: Song?,
    isPlaying: Boolean,
    playlists: List<Playlist> = emptyList(),
    recentSearches: List<String> = emptyList(),
    recentlyPlayed: List<Song> = emptyList(),
    onlineResults: List<Song> = emptyList(),
    onlinePlaylists: List<com.example.data.repository.ArtistPlaylistBundle> = emptyList(),
    onlineAlbums: List<com.example.data.repository.ArtistAlbumItem> = emptyList(),
    isSearchingOnline: Boolean = false,
    userProfile: UserTasteProfile? = null,
    personalizationEnabled: Boolean = true,
    onSongClick: (Song, List<Song>) -> Unit,
    onArtistClick: (String) -> Unit,
    onArtistProfileClick: ((String, String) -> Unit)? = null,
    onRemotePlaylistClick: ((com.example.data.repository.ArtistPlaylistBundle) -> Unit)? = null,
    onOnlineAlbumClick: ((com.example.data.repository.ArtistAlbumItem) -> Unit)? = null,
    onFavoriteToggle: (Song) -> Unit,
    onSavePlaylist: ((String, List<Song>) -> Unit)? = null,
    onSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSwarixColors.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var showVoiceDialog by remember { mutableStateOf(false) }
    var voiceSearchResult by remember { mutableStateOf<VoiceSearchResult?>(null) }
    val filterTabs = listOf("All", "Vector", "Lyrics", "Fuzzy", "Songs", "Artists", "Albums", "Playlists")

    val moodCategories = remember {
        listOf(
            MoodCategory("Happy", "😊", AccentAmber),
            MoodCategory("Sad", "🌧️", AccentBlue),
            MoodCategory("Love", "❤️", AccentRose),
            MoodCategory("Focus", "🎯", AccentTeal),
            MoodCategory("Party", "✨", AccentPurple),
            MoodCategory("Devotional", "🪔", Color(0xFFD48B47))
        )
    }

    val trendingPicks = remember {
        listOf(
            Pair("India Top 50", "https://images.unsplash.com/photo-1514525253161-7a46d19cd819?w=400&auto=format&fit=crop&q=80"),
            Pair("Global Top 50", "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=400&auto=format&fit=crop&q=80"),
            Pair("Spotify & Apple Hits", "https://images.unsplash.com/photo-1493225457124-a3eb161ffa5f?w=400&auto=format&fit=crop&q=80"),
            Pair("Punjabi & Haryanvi", "https://images.unsplash.com/photo-1508700115892-45ecd05ae2ad?w=400&auto=format&fit=crop&q=80"),
            Pair("Viral Hits", "https://images.unsplash.com/photo-1470225620780-dba8ba36b745?w=400&auto=format&fit=crop&q=80"),
            Pair("New Releases", "https://images.unsplash.com/photo-1492684223066-81342ee5ff30?w=400&auto=format&fit=crop&q=80")
        )
    }

    var selectedArtistRegion by remember { mutableStateOf<com.example.core.catalog.ArtistRegionCategory?>(null) }
    var expandAllSingersGrid by remember { mutableStateOf(false) }

    val popularArtists by produceState(
        initialValue = emptyList<com.example.core.model.Artist>(),
        key1 = selectedArtistRegion
    ) {
        value = withContext(Dispatchers.Default) {
            com.example.core.catalog.ArtistCatalogRegistry.toDomainArtists(selectedArtistRegion)
        }
    }

    val quickPickSongs by produceState(
        initialValue = emptyList<Song>(),
        key1 = allSongs
    ) {
        value = withContext(Dispatchers.Default) {
            val realHits = allSongs.filter { s ->
                val t = s.title.lowercase()
                val a = s.artist.lowercase()
                !t.contains("lofi") && !t.contains("lo-fi") &&
                    !t.contains("meditation") && !t.contains("zen ") &&
                    !a.contains("native american")
            }
            (realHits.ifEmpty { allSongs }).sortedByDescending { it.playCount }.take(8)
        }
    }

    val exactArtistMatch = remember(searchQuery) {
        com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(searchQuery)
    }

    val filteredSongs by produceState(
        initialValue = emptyList<Song>(),
        searchQuery,
        selectedFilter,
        allSongs
    ) {
        val q = searchQuery.trim().lowercase()
        value = if (q.isEmpty()) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
                allSongs.filter { song ->
                    when (selectedFilter) {
                        "Songs" -> song.title.lowercase().contains(q)
                        "Artists" -> song.artist.lowercase().contains(q)
                        "Albums" -> song.album.lowercase().contains(q)
                        else -> song.title.lowercase().contains(q) ||
                                song.artist.lowercase().contains(q) ||
                                song.album.lowercase().contains(q)
                    }
                }
            }
        }
    }

    val matchingArtists by produceState(
        initialValue = emptyList<Artist>(),
        searchQuery,
        allSongs,
        onlineResults
    ) {
        val q = searchQuery.trim().lowercase()
        value = if (q.isEmpty()) {
            emptyList()
        } else {
            delay(100L)
            withContext(Dispatchers.Default) {
                val allRegistered = com.example.core.catalog.ArtistCatalogRegistry.findMatchingArtists(q)
                val combined = (onlineResults + allSongs).distinctBy { it.id }
                val registeredMapped = allRegistered.map { reg ->
                    val artistSongsCount = combined.count { it.artist.contains(reg.name, ignoreCase = true) }
                    val cachedFace = com.example.data.remote.JioSaavnService.getCachedArtistPortrait(reg.name)
                    val bestArt = cachedFace.ifBlank {
                        reg.artworkUri.ifBlank {
                            combined.firstOrNull { it.artist.contains(reg.name, ignoreCase = true) && it.artworkUri.isNotBlank() }?.artworkUri.orEmpty()
                        }
                    }
                    Artist(
                        name = reg.name,
                        songCount = if (artistSongsCount > 0) artistSongsCount else 50,
                        artworkUri = bestArt
                    )
                }
                val dynamicMatches = combined.groupBy { it.artist }
                    .filter { (artistName, _) -> artistName.lowercase().contains(q) || q.contains(artistName.lowercase()) }
                    .map { (artistName, songs) ->
                        val cachedFace = com.example.data.remote.JioSaavnService.getCachedArtistPortrait(artistName)
                        val verifiedPhoto = cachedFace.ifBlank {
                            com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(artistName)?.artworkUri.orEmpty()
                        }
                        Artist(
                            name = artistName,
                            songCount = songs.size,
                            artworkUri = verifiedPhoto.ifBlank {
                                songs.firstOrNull { it.artworkUri.isNotBlank() }?.artworkUri ?: ""
                            }
                        )
                    }
                (registeredMapped + dynamicMatches).distinctBy { it.name.lowercase() }
            }
        }
    }

    val recentDisplaySongs = remember(recentlyPlayed) {
        recentlyPlayed.take(8)
    }

    val recommendedSongs by produceState(
        initialValue = emptyList<Song>(),
        allSongs,
        recentlyPlayed,
        userProfile,
        personalizationEnabled
    ) {
        value = if (allSongs.isNotEmpty()) {
            withContext(Dispatchers.Default) {
                SmartRecommendationEngine.getPersonalizedRecommendations(
                    pool = allSongs,
                    userProfile = userProfile,
                    sessionHistory = recentlyPlayed,
                    personalizationEnabled = personalizationEnabled,
                    limit = 8
                )
            }
        } else {
            emptyList()
        }
    }

    val elasticResponse by produceState<ElasticVectorSearchResponse?>(
        initialValue = null,
        searchQuery,
        onlineResults,
        allSongs
    ) {
        value = if (searchQuery.isBlank()) {
            null
        } else {
            delay(140L)
            withContext(Dispatchers.Default) {
                val pool = (onlineResults + allSongs).distinctBy { it.id }
                SwarixElasticVectorSearchEngine.search(searchQuery, pool, limit = 100)
            }
        }
    }

    val hitMetadataBySongId = remember(elasticResponse) {
        val map = LinkedHashMap<String, ElasticVectorHit>()
        elasticResponse?.let { resp ->
            (resp.primaryHits + resp.lyricHits + resp.fuzzyHits + resp.relatedVectorSongs).forEach { hit ->
                map.putIfAbsent(hit.song.id, hit)
            }
        }
        map
    }

    val rankedMatches by produceState(
        initialValue = emptyList<com.example.core.search.ScoredSearchResult>(),
        searchQuery,
        onlineResults,
        allSongs
    ) {
        value = if (searchQuery.isBlank()) {
            emptyList()
        } else {
            delay(180L)
            withContext(Dispatchers.Default) {
                val pool = (onlineResults + allSongs).distinctBy { it.id }
                com.example.core.search.SmartSearchEngine.rankSongsForQuery(searchQuery, pool, limit = 100)
            }
        }
    }

    val displaySongs by produceState(
        initialValue = emptyList<Song>(),
        voiceSearchResult,
        selectedFilter,
        elasticResponse,
        rankedMatches,
        onlineResults,
        filteredSongs
    ) {
        val voice = voiceSearchResult
        value = if (voice != null && selectedFilter == "All" && voice.matchedSongs.isNotEmpty()) {
            voice.matchedSongs
        } else {
            withContext(Dispatchers.Default) {
                val elastic = elasticResponse
                when (selectedFilter) {
                    "Vector" -> {
                        val rel = elastic?.relatedVectorSongs.orEmpty().map { it.song }
                        val sem = elastic?.primaryHits.orEmpty()
                            .filter { it.vectorScore >= 0.20f }
                            .sortedByDescending { it.vectorScore }
                            .map { it.song }
                        (rel + sem + (elastic?.primaryHits.orEmpty().map { it.song })).distinctBy { it.id }
                    }
                    "Lyrics" -> {
                        elastic?.lyricHits.orEmpty().map { it.song }.distinctBy { it.id }
                    }
                    "Fuzzy" -> {
                        val fuz = elastic?.fuzzyHits.orEmpty().map { it.song }
                        val pri = elastic?.primaryHits.orEmpty().map { it.song }
                        (fuz + pri).distinctBy { it.id }
                    }
                    else -> {
                        val matchedArtist = com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(searchQuery)
                        val elasticPrimary = elastic?.primaryHits.orEmpty().map { it.song }
                        val ranked = rankedMatches.map { it.song }
                        if (matchedArtist != null && onlineResults.isNotEmpty() && (selectedFilter == "All" || selectedFilter == "Songs" || selectedFilter == "Artists")) {
                            val artistNameLower = matchedArtist.name.lowercase()
                            val onlineFirst = onlineResults.filter { it.artist.lowercase().contains(artistNameLower) }
                            val localFirst = filteredSongs.filter { it.artist.lowercase().contains(artistNameLower) }
                            (onlineFirst + localFirst + elasticPrimary + onlineResults + ranked + filteredSongs).distinctBy { it.id }
                        } else if (elasticPrimary.isNotEmpty() || ranked.isNotEmpty()) {
                            if (selectedFilter == "All" || selectedFilter == "Songs") {
                                (elasticPrimary + ranked + onlineResults + filteredSongs).distinctBy { it.id }
                            } else {
                                val q = searchQuery.trim().lowercase()
                                val combined = (elasticPrimary + ranked).distinctBy { it.id }
                                combined.filter {
                                    when (selectedFilter) {
                                        "Artists" -> it.artist.lowercase().contains(q)
                                        "Albums" -> it.album.lowercase().contains(q)
                                        else -> true
                                    }
                                }.ifEmpty { combined }
                            }
                        } else if (onlineResults.isNotEmpty()) {
                            (onlineResults + filteredSongs).distinctBy { it.id }
                        } else {
                            filteredSongs
                        }
                    }
                }
            }
        }
    }

    val artistDiscography by produceState(
        initialValue = emptyList<Song>(),
        matchingArtists,
        displaySongs
    ) {
        val topArtistName = matchingArtists.firstOrNull()?.name
        value = if (topArtistName.isNullOrBlank()) {
            emptyList()
        } else {
            withContext(Dispatchers.Default) {
                displaySongs.filter { it.artist.contains(topArtistName, ignoreCase = true) }
            }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.mainBackground)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp)
    ) {
        // Search Input Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = {
                    searchQuery = it
                    onSearch(it)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("search_input_field"),
                placeholder = {
                    Text(
                        text = "What do you want to listen to?",
                        color = colors.mutedText
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = colors.secondaryText
                    )
                },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = {
                                searchQuery = ""
                                voiceSearchResult = null
                            }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Clear",
                                    tint = colors.mutedText
                                )
                            }
                        }
                        IconButton(
                            onClick = { showVoiceDialog = true },
                            modifier = Modifier.testTag("btn_voice_search")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Voice Search",
                                tint = colors.primaryAccent
                            )
                        }
                    }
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
        }
        // 1. Search Query History (Recent Searches)
        if (searchQuery.isBlank() && recentSearches.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Searches",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText
                        )
                    )
                    TextButton(onClick = onClearRecentSearches) {
                        Text("Clear all", color = colors.secondaryText)
                    }
                }
            }

            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(recentSearches, key = { "q_$it" }) { query ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .border(1.dp, colors.divider.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                                .clickable {
                                    searchQuery = query
                                    onSearch(query)
                                },
                            color = colors.elevatedSurface,
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = colors.secondaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = query,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = colors.primaryText,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Listening History / Recently Played (Only tracks actually played by the user)
        if (searchQuery.isBlank() && recentDisplaySongs.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recently Played",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText
                        )
                    )
                }
            }

            items(recentDisplaySongs, key = { "recent_${it.id}" }) { song ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSongClick(song, emptyList()) }
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.surface)
                    ) {
                        AsyncImage(
                            model = song.artworkUri,
                            contentDescription = song.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = if (song.id == currentPlayingSong?.id) Color(0xFF1ED760) else colors.primaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Song • ${song.artist}",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = colors.secondaryText
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onFavoriteToggle(song) }) {
                        Icon(
                            imageVector = if (song.isFavorite) Icons.Default.Favorite else Icons.Default.PlaylistAdd,
                            contentDescription = "Save",
                            tint = if (song.isFavorite) Color(0xFF1ED760) else colors.mutedText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Spotify-style "Recommended for You • Based on your listening"
        if (searchQuery.isBlank() && recommendedSongs.isNotEmpty()) {
            val anchorSong = allSongs.firstOrNull()
            item {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = colors.primaryAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Column {
                        Text(
                            text = "Recommended for You",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText
                            )
                        )
                        if (anchorSong != null) {
                            Text(
                                text = "Similar vibe to '${anchorSong.title}' by ${anchorSong.artist}",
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

            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(recommendedSongs, key = { "rec_${it.id}" }) { recSong ->
                        Surface(
                            modifier = Modifier
                                .width(136.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSongClick(recSong, emptyList()) }
                                .testTag("rec_song_${recSong.id}"),
                            color = colors.elevatedSurface
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(120.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.surface)
                                ) {
                                    AsyncImage(
                                        model = recSong.artworkUri,
                                        contentDescription = recSong.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = recSong.title,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primaryText,
                                        fontSize = 12.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = recSong.artist,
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
            }
        }

        // Category Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filterTabs.forEach { tab ->
                    val isSelected = tab == selectedFilter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = tab },
                        label = { Text(tab) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primaryAccent,
                            selectedLabelColor = colors.mainBackground,
                            containerColor = colors.surface,
                            labelColor = colors.secondaryText
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = colors.divider
                        ),
                        shape = RoundedCornerShape(20.dp)
                    )
                }
            }
        }

        // AI Voice Search Companion Result Card
        if (voiceSearchResult != null) {
            val result = voiceSearchResult!!
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .testTag("voice_search_ai_card"),
                    color = colors.elevatedSurface
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        colors.primaryAccent.copy(alpha = 0.22f),
                                        Color(0xFF1DB954).copy(alpha = 0.12f)
                                    )
                                )
                            )
                            .padding(16.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = colors.primaryAccent.copy(alpha = 0.2f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Mic,
                                                contentDescription = null,
                                                tint = colors.primaryAccent,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "SWARIX AI VOICE",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.primaryAccent,
                                                    fontSize = 10.sp
                                                )
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Text(
                                        text = "\"${result.spokenQuery}\"",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primaryText
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                IconButton(
                                    onClick = { voiceSearchResult = null },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = "Dismiss",
                                        tint = colors.mutedText,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Text(
                                text = result.aiResponseSummary,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.primaryText,
                                    lineHeight = 20.sp
                                )
                            )

                            if (result.matchedSongs.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = colors.primaryAccent,
                                        modifier = Modifier.bouncyClick {
                                            onSongClick(result.matchedSongs.first(), result.matchedSongs)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = colors.mainBackground,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Play All (${result.matchedSongs.size})",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.mainBackground
                                                )
                                            )
                                        }
                                    }

                                    val playlistTitle = result.suggestedPlaylistTitle
                                    if (onSavePlaylist != null && playlistTitle != null) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = colors.surface,
                                            modifier = Modifier.bouncyClick {
                                                onSavePlaylist(playlistTitle, result.matchedSongs)
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Save Playlist",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = colors.primaryText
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
            }
        }

        if (searchQuery.isNotBlank()) {
            if (isSearchingOnline) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            color = colors.primaryAccent,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Searching Bollywood, Haryanvi & Global catalog...",
                            style = MaterialTheme.typography.bodyMedium.copy(color = colors.secondaryText)
                        )
                    }
                }
            }

            // Elasticsearch "Did you mean?" Spell-Correction Pill
            val corrected = elasticResponse?.correctedQuery
            if (!corrected.isNullOrBlank() && !corrected.equals(searchQuery.trim(), ignoreCase = true)) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                searchQuery = corrected
                                onSearch(corrected)
                            }
                            .testTag("search_did_you_mean"),
                        color = colors.primaryAccent.copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, colors.primaryAccent.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Did you mean: \"$corrected\"",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = colors.primaryAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                            Text(
                                text = "Tap to apply",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = colors.secondaryText
                                )
                            )
                        }
                    }
                }
            }

            // Matching Artists Section: show prominently when query targets a singer or Artists tab
            if (matchingArtists.isNotEmpty() && (exactArtistMatch != null || selectedFilter == "Artists")) {
                val dominantArtist = matchingArtists.first()

                item {
                    Text(
                        text = "Artist Spotlight",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                items(matchingArtists.take(1), key = { "artist_${it.name}" }) { artist ->
                    val verifiedArt = artist.artworkUri.ifBlank {
                        popularArtists.find { it.name.equals(artist.name, ignoreCase = true) }?.artworkUri.orEmpty()
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (onArtistProfileClick != null) {
                                    onArtistProfileClick(artist.name, verifiedArt)
                                } else {
                                    onArtistClick(artist.name)
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        color = Color.Transparent
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtistAvatarCircle(
                                artistName = artist.name,
                                initialArtwork = verifiedArt,
                                size = 64.dp,
                                borderColor = colors.primaryAccent
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = artist.name,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = colors.primaryText
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Verified Artist • ${if (artistDiscography.isNotEmpty()) artistDiscography.size else artist.songCount} Songs Catalog",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = colors.primaryAccent
                                    )
                                )
                            }
                        }
                    }
                }

                // Official Complete Artist Discography Playlist Card
                if (artistDiscography.isNotEmpty()) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(20.dp)),
                            color = colors.elevatedSurface,
                            border = androidx.compose.foundation.BorderStroke(1.2.dp, colors.primaryAccent.copy(alpha = 0.55f))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.primaryAccent.copy(alpha = 0.20f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = colors.primaryAccent,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "This Is ${dominantArtist.name}",
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primaryText
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Complete Discography Playlist (Hit to Classic • ${artistDiscography.size} Tracks)",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                color = colors.primaryAccent
                                            ),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(20.dp))
                                            .clickable { onSongClick(artistDiscography.first(), artistDiscography) },
                                        color = colors.primaryAccent,
                                        shape = RoundedCornerShape(20.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 10.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = Color(0xFF111317),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Play All Songs",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    color = Color(0xFF111317),
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                        }
                                    }
                                    if (onSavePlaylist != null) {
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(20.dp))
                                                .clickable {
                                                    onSavePlaylist("This Is ${dominantArtist.name}", artistDiscography)
                                                },
                                            color = colors.surface,
                                            border = androidx.compose.foundation.BorderStroke(1.2.dp, colors.primaryAccent.copy(alpha = 0.7f)),
                                            shape = RoundedCornerShape(20.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(vertical = 10.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlaylistAdd,
                                                    contentDescription = null,
                                                    tint = colors.primaryAccent,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Save Playlist",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        color = colors.primaryText,
                                                        fontWeight = FontWeight.SemiBold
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
            }

            if (onlineAlbums.isNotEmpty() && (selectedFilter == "All" || selectedFilter == "Albums")) {
                item {
                    Text(
                        text = "Movies & Albums (${onlineAlbums.size})",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(onlineAlbums, key = { "search_alb_${it.id}_${it.title}" }) { album ->
                            Surface(
                                modifier = Modifier
                                    .width(150.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (onOnlineAlbumClick != null) {
                                            onOnlineAlbumClick(album)
                                        } else {
                                            searchQuery = album.title
                                            onSearch(album.title)
                                        }
                                    },
                                color = colors.elevatedSurface
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(134.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.surface)
                                    ) {
                                        AsyncImage(
                                            model = album.artworkUri,
                                            contentDescription = album.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = album.title,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primaryText,
                                            fontSize = 12.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (album.tracks.isNotEmpty()) "${album.tracks.size} movie songs" else "Tap for full movie album",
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
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            if (onlinePlaylists.isNotEmpty() && (selectedFilter == "All" || selectedFilter == "Playlists")) {
                item {
                    Text(
                        text = "Curated Playlists (${onlinePlaylists.size})",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(onlinePlaylists, key = { "search_pl_${it.playlist.id}_${it.playlist.name}" }) { bundle ->
                            Surface(
                                modifier = Modifier
                                    .width(150.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (onRemotePlaylistClick != null) {
                                            onRemotePlaylistClick(bundle)
                                        } else if (bundle.tracks.isNotEmpty()) {
                                            onSongClick(bundle.tracks.first(), bundle.tracks)
                                        }
                                    },
                                color = colors.elevatedSurface
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(134.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(colors.surface)
                                    ) {
                                        AsyncImage(
                                            model = bundle.playlist.coverUri,
                                            contentDescription = bundle.playlist.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = bundle.playlist.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primaryText,
                                            fontSize = 12.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${bundle.tracks.size} songs",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            color = colors.secondaryText,
                                            fontSize = 11.sp
                                        )
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            item {
                Text(
                    text = "Songs (${displaySongs.size})",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }

            if (displaySongs.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No songs found for \"$searchQuery\"",
                            style = MaterialTheme.typography.titleMedium.copy(color = colors.secondaryText),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Check spelling or search by artist or album",
                            style = MaterialTheme.typography.bodyMedium.copy(color = colors.mutedText),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                items(displaySongs, key = { "search_${it.id}" }) { song ->
                    val hitInfo = hitMetadataBySongId[song.id]
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SongRowItem(
                            song = song,
                            isPlaying = song.id == currentPlayingSong?.id && isPlaying,
                            onSongClick = { onSongClick(song, displaySongs) },
                            onFavoriteToggle = { onFavoriteToggle(song) }
                        )
                        if (hitInfo != null && (
                                hitInfo.matchKind == SearchMatchKind.LYRICS ||
                                hitInfo.matchKind == SearchMatchKind.FUZZY_TYPO ||
                                hitInfo.matchKind == SearchMatchKind.PHONETIC ||
                                hitInfo.matchKind == SearchMatchKind.VECTOR_SEMANTIC ||
                                !hitInfo.matchedSnippet.isNullOrBlank()
                            )
                        ) {
                            val labelText = hitInfo.matchedSnippet?.takeIf { it.isNotBlank() }?.let { snip ->
                                "${hitInfo.matchKind.badgeLabel}: \"$snip\""
                            } ?: hitInfo.matchKind.badgeLabel
                            Text(
                                text = labelText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = colors.primaryAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 76.dp, end = 16.dp, bottom = 6.dp)
                            )
                        }
                    }
                }

                // Vector Search: Related & Sonic Similar Tracks
                val vectorRelated = elasticResponse?.relatedVectorSongs.orEmpty()
                if (vectorRelated.isNotEmpty() && selectedFilter != "Vector" && selectedFilter != "Lyrics") {
                    item {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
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
                                text = "Related & Vector Similar Songs",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryText
                                )
                            )
                        }
                    }

                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(vectorRelated.take(12), key = { "vec_rel_${it.song.id}" }) { hit ->
                                Surface(
                                    modifier = Modifier
                                        .width(138.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            val queue = vectorRelated.map { it.song }
                                            onSongClick(hit.song, queue)
                                        }
                                        .testTag("vector_related_${hit.song.id}"),
                                    color = colors.elevatedSurface
                                ) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .size(122.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(colors.surface)
                                        ) {
                                            AsyncImage(
                                                model = hit.song.artworkUri,
                                                contentDescription = hit.song.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Surface(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color.Black.copy(alpha = 0.72f)
                                            ) {
                                                Text(
                                                    text = "${(hit.vectorScore * 100).toInt()}%",
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        color = Color(0xFF1ED760),
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 10.sp
                                                    ),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = hit.song.title,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primaryText,
                                                fontSize = 12.sp
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = hit.song.artist,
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
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        } else {
            // Default Discovery Screen

            // Trending Now
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.TrendingUp,
                            contentDescription = null,
                            tint = colors.primaryAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Trending Now",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText
                            )
                        )
                    }
                }
            }

            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(trendingPicks, key = { it.first }) { (title, img) ->
                        Surface(
                            modifier = Modifier
                                .width(120.dp)
                                .height(130.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    searchQuery = title
                                    selectedFilter = "All"
                                    onSearch(title)
                                }
                                .testTag("trending_${title.lowercase()}"),
                            color = colors.elevatedSurface
                        ) {
                            Column {
                                AsyncImage(
                                    model = img,
                                    contentDescription = title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(90.dp)
                                )
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primaryText
                                    ),
                                    modifier = Modifier.padding(6.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Movies, Horror, Punjabi & Romantic Quick Discover
            item {
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Movies, Horror, Punjabi & Romantic",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            item {
                val quickDiscoverTags = remember {
                    listOf(
                        "Mustafa Zahid",
                        "Blood Money",
                        "Horror Movies",
                        "Punjabi Hits",
                        "Kunal Khemu",
                        "Pranay M. Rijia",
                        "1920 Evil Returns",
                        "Raaz",
                        "Romantic Hits",
                        "Arjan Dhillon",
                        "Babbu Maan"
                    )
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(quickDiscoverTags, key = { "quick_disc_$it" }) { tag ->
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.dp, colors.primaryAccent.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
                                .clickable {
                                    searchQuery = tag
                                    onSearch(tag)
                                },
                            color = colors.elevatedSurface,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = colors.primaryText,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Browse by Mood
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Browse by Mood",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(moodCategories, key = { "mood_${it.name}" }) { mood ->
                        Surface(
                            modifier = Modifier
                                .size(width = 80.dp, height = 75.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    searchQuery = mood.name
                                    onSearch(mood.name)
                                }
                                .testTag("search_mood_${mood.name.lowercase()}"),
                            color = colors.elevatedSurface
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(text = mood.emoji, fontSize = 24.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = mood.name,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primaryText
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Popular Artists with Region / Genre Filter Chips (All 150+ Bollywood, Punjabi, Haryanvi, Indie, South & Hip-Hop Singers)
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Popular Singers Directory",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = colors.primaryText
                        )
                    )
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { expandAllSingersGrid = !expandAllSingersGrid },
                        color = colors.primaryAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(0.8.dp, colors.primaryAccent.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = if (expandAllSingersGrid) "Collapse Grid" else "See All ${popularArtists.size}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = colors.primaryAccent,
                                fontWeight = FontWeight.SemiBold
                            ),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedArtistRegion == null,
                        onClick = { selectedArtistRegion = null },
                        label = { Text("All (${com.example.core.catalog.ArtistCatalogRegistry.allArtists.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.primaryAccent,
                            selectedLabelColor = colors.mainBackground
                        )
                    )
                    com.example.core.catalog.ArtistRegionCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = selectedArtistRegion == cat,
                            onClick = { selectedArtistRegion = cat },
                            label = { Text(cat.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.primaryAccent,
                                selectedLabelColor = colors.mainBackground
                            )
                        )
                    }
                }
            }

            if (expandAllSingersGrid) {
                val artistGridRows = popularArtists.chunked(4)
                items(artistGridRows, key = { row -> "artist_grid_${row.first().name}" }) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { artist ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable {
                                        val cachedOrInitial = artist.artworkUri.ifBlank {
                                            com.example.data.remote.JioSaavnService.getCachedArtistPortrait(artist.name)
                                        }
                                        if (onArtistProfileClick != null) {
                                            onArtistProfileClick(artist.name, cachedOrInitial)
                                        } else {
                                            onArtistClick(artist.name)
                                            searchQuery = artist.name
                                        }
                                    }
                            ) {
                                ArtistAvatarCircle(
                                    artistName = artist.name,
                                    initialArtwork = artist.artworkUri,
                                    size = 64.dp,
                                    borderColor = colors.primaryAccent.copy(alpha = 0.45f)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = artist.name,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.primaryText
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        repeat(4 - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(popularArtists, key = { "search_pop_artist_${it.name}" }) { artist ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(80.dp)
                                    .clickable {
                                        val cachedOrInitial = artist.artworkUri.ifBlank {
                                            com.example.data.remote.JioSaavnService.getCachedArtistPortrait(artist.name)
                                        }
                                        if (onArtistProfileClick != null) {
                                            onArtistProfileClick(artist.name, cachedOrInitial)
                                        } else {
                                            onArtistClick(artist.name)
                                            searchQuery = artist.name
                                        }
                                    }
                            ) {
                                ArtistAvatarCircle(
                                    artistName = artist.name,
                                    initialArtwork = artist.artworkUri,
                                    size = 72.dp,
                                    borderColor = colors.primaryAccent.copy(alpha = 0.40f)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = artist.name,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = colors.primaryText
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Quick Picks
            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Quick Picks",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        color = colors.primaryText
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            items(quickPickSongs, key = { "quick_pick_${it.id}" }) { song ->
                SongRowItem(
                    song = song,
                    isPlaying = song.id == currentPlayingSong?.id && isPlaying,
                    onSongClick = { onSongClick(song, emptyList()) },
                    onFavoriteToggle = { onFavoriteToggle(song) }
                )
            }
        }
    }

    if (showVoiceDialog) {
        VoiceSearchDialog(
            onDismiss = { showVoiceDialog = false },
            onVoiceResult = { query ->
                searchQuery = query
                onSearch(query)
                val result = VoiceSearchEngine.processVoiceQuery(query, allSongs, playlists)
                voiceSearchResult = result
                showVoiceDialog = false
                if (result.autoPlayCandidate != null) {
                    onSongClick(result.autoPlayCandidate, result.matchedSongs)
                }
            }
        )
    }
}
