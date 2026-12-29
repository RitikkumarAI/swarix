package com.example.ui.screens.artist

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.example.core.model.Artist
import com.example.core.model.Song
import com.example.ui.components.SongRowItem
import com.example.ui.components.bouncyClick
import com.example.ui.theme.LocalSwarixColors

@Composable
fun ArtistProfileScreen(
    artistName: String,
    artistArtworkUri: String,
    artistSongs: List<Song>,
    onSongClick: (Song) -> Unit,
    onFavoriteToggle: (Song) -> Unit,
    onPlayAll: (List<Song>) -> Unit = {},
    onShuffleAll: (List<Song>) -> Unit = {},
    onRelatedArtistClick: (String, String) -> Unit = { _, _ -> },
    onDownloadAll: ((List<Song>) -> Unit)? = null,
    isBatchDownloading: Boolean = false,
    batchProgress: Pair<Int, Int> = 0 to 0,
    artistAlbums: List<com.example.data.repository.ArtistAlbumItem> = emptyList(),
    artistPlaylists: List<com.example.data.repository.ArtistPlaylistBundle> = emptyList(),
    isLoadingCatalog: Boolean = false,
    onAlbumClick: ((com.example.data.repository.ArtistAlbumItem) -> Unit)? = null,
    onPlaylistClick: ((com.example.data.repository.ArtistPlaylistBundle) -> Unit)? = null,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSwarixColors.current
    val listState = rememberLazyListState()
    var selectedTab by remember { mutableStateOf("Popular") }
    val artistViewModel: ArtistViewModel = viewModel()
    val biographyState by artistViewModel.biographyState.collectAsStateWithLifecycle()

    val fallbackArtists = remember {
        com.example.core.catalog.ArtistCatalogRegistry.toDomainArtists().take(40)
    }

    val relatedArtists = remember(artistName) {
        val currentCat = com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(artistName)?.category
        val sameCat = if (currentCat != null) {
            com.example.core.catalog.ArtistCatalogRegistry.toDomainArtists(currentCat)
        } else {
            fallbackArtists
        }
        (sameCat + fallbackArtists)
            .distinctBy { it.name.lowercase() }
            .filter { !it.name.equals(artistName, ignoreCase = true) }
            .take(15)
    }

    // Combine server-fetched albums + song-grouped albums
    val albums = remember(artistSongs, artistAlbums) {
        val groupedFromSongs = artistSongs
            .filter { it.album.isNotBlank() && !it.album.equals("Single", ignoreCase = true) && !it.album.equals("Swarix Music", ignoreCase = true) }
            .groupBy { it.album }
            .map { (albumTitle, tracks) ->
                com.example.data.repository.ArtistAlbumItem(
                    id = "grp_${albumTitle.hashCode()}",
                    title = albumTitle,
                    artworkUri = tracks.firstOrNull { it.artworkUri.isNotBlank() }?.artworkUri.orEmpty(),
                    tracks = tracks
                )
            }
        (artistAlbums + groupedFromSongs)
            .distinctBy { it.title.lowercase() }
    }

    val singlesAndEPs = remember(artistSongs) {
        artistSongs.filter { it.album.isBlank() || it.album.contains("Single", ignoreCase = true) || it.album.contains("Ep", ignoreCase = true) }
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == "Biography" && biographyState is BiographyUiState.Idle) {
            artistViewModel.fetchBiography(artistName)
        }
    }

    val scrollOffset = remember { derivedStateOf { listState.firstVisibleItemScrollOffset } }
    val headerAlpha by animateFloatAsState(targetValue = (1f - (scrollOffset.value / 400f)).coerceIn(0f, 1f), label = "header_alpha")

    val context = androidx.compose.ui.platform.LocalContext.current
    val resolvedBannerUrl by produceState(
        initialValue = com.example.data.remote.JioSaavnService.getCachedArtistPortrait(artistName).ifBlank { artistArtworkUri },
        artistName,
        artistArtworkUri
    ) {
        val current = value
        val isVerifiedFace = current.contains("/artists/") || current.contains("/images/artist/")
        if (current.isBlank() || !isVerifiedFace || current.contains("150x150") || current.contains("50x50") || current.contains("wikimedia") || current.contains("unsplash")) {
            val hd = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.example.data.remote.JioSaavnService.resolveArtistPortrait(artistName)
            }
            if (hd.isNotBlank()) value = hd
        }
    }

    Box(modifier = modifier.fillMaxSize().background(colors.mainBackground)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 120.dp)
        ) {
            item {
                // Collapsible Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .graphicsLayer { alpha = headerAlpha }
                ) {
                    AsyncImage(
                        model = remember(resolvedBannerUrl) {
                            coil.request.ImageRequest.Builder(context)
                                .data(resolvedBannerUrl)
                                .size(1024, 1024)
                                .scale(coil.size.Scale.FILL)
                                .crossfade(false)
                                .build()
                        },
                        contentDescription = artistName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f), colors.mainBackground)))
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Verified,
                                contentDescription = "Verified Artist",
                                tint = colors.primaryAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Verified Artist",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = colors.primaryAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = artistName,
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${artistSongs.size} verified catalog songs",
                            style = MaterialTheme.typography.bodyMedium.copy(color = Color(0xFFE5C07B))
                        )
                    }
                }
            }

            // Play All & Shuffle Buttons
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Play Button
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .bouncyClick {
                                if (artistSongs.isNotEmpty()) {
                                    onPlayAll(artistSongs)
                                }
                            },
                        color = Color(0xFF1ED760),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Play",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = Color.Black,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }

                    // Shuffle Button
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(24.dp))
                            .bouncyClick {
                                if (artistSongs.isNotEmpty()) {
                                    onShuffleAll(artistSongs)
                                }
                            },
                        color = colors.elevatedSurface,
                        border = androidx.compose.foundation.BorderStroke(1.2.dp, colors.divider),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = null,
                                tint = colors.primaryText,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Shuffle",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    color = colors.primaryText,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }

                    // 1-Tap Batch Download Button
                    IconButton(
                        onClick = { onDownloadAll?.invoke(artistSongs) },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(colors.elevatedSurface)
                            .border(1.2.dp, colors.divider, RoundedCornerShape(24.dp))
                            .testTag("btn_download_artist_all")
                    ) {
                        if (isBatchDownloading) {
                            CircularProgressIndicator(
                                progress = { if (batchProgress.second > 0) batchProgress.first.toFloat() / batchProgress.second.toFloat() else 0f },
                                color = Color(0xFF1ED760),
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = "Download All Songs by $artistName",
                                tint = Color(0xFF1ED760),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            // Tab Selection: Popular / Albums / Playlists / All Songs / About
            if (isLoadingCatalog) {
                item {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        color = Color(0xFF1ED760),
                        trackColor = colors.divider
                    )
                }
            }

            item {
                ScrollableTabRow(
                    selectedTabIndex = when (selectedTab) {
                        "Popular" -> 0
                        "Albums" -> 1
                        "Playlists" -> 2
                        "Discography" -> 3
                        else -> 4
                    },
                    containerColor = colors.mainBackground,
                    contentColor = colors.primaryAccent,
                    edgePadding = 16.dp
                ) {
                    Tab(
                        selected = selectedTab == "Popular",
                        onClick = { selectedTab = "Popular" },
                        text = { Text("Popular", fontWeight = if (selectedTab == "Popular") FontWeight.Bold else FontWeight.Normal) }
                    )
                    Tab(
                        selected = selectedTab == "Albums",
                        onClick = { selectedTab = "Albums" },
                        text = { Text("Albums (${albums.size})", fontWeight = if (selectedTab == "Albums") FontWeight.Bold else FontWeight.Normal) }
                    )
                    Tab(
                        selected = selectedTab == "Playlists",
                        onClick = { selectedTab = "Playlists" },
                        text = { Text("Playlists (${artistPlaylists.size})", fontWeight = if (selectedTab == "Playlists") FontWeight.Bold else FontWeight.Normal) }
                    )
                    Tab(
                        selected = selectedTab == "Discography",
                        onClick = { selectedTab = "Discography" },
                        text = { Text("All Songs (${artistSongs.size})", fontWeight = if (selectedTab == "Discography") FontWeight.Bold else FontWeight.Normal) }
                    )
                    Tab(
                        selected = selectedTab == "Biography",
                        onClick = { selectedTab = "Biography" },
                        text = { Text("About", fontWeight = if (selectedTab == "Biography") FontWeight.Bold else FontWeight.Normal) }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            when (selectedTab) {
                "Popular" -> {
                    item {
                        Text(
                            text = "Popular Songs",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText
                            ),
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }

                    items(artistSongs.take(15), key = { "art_pop_${it.id}" }) { song ->
                        SongRowItem(
                            song = song,
                            isPlaying = false,
                            onSongClick = { onSongClick(song) },
                            onFavoriteToggle = { onFavoriteToggle(song) }
                        )
                    }

                    // Albums Row Section
                    if (albums.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Albums & Compilations",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryText
                                ),
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }

                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(albums, key = { "art_alb_row_${it.id}_${it.title}" }) { album ->
                                    Surface(
                                        modifier = Modifier
                                            .width(140.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .bouncyClick {
                                                if (onAlbumClick != null) {
                                                    onAlbumClick(album)
                                                } else if (album.tracks.isNotEmpty()) {
                                                    onSongClick(album.tracks.first())
                                                }
                                            },
                                        color = colors.elevatedSurface
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(120.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(colors.surface)
                                            ) {
                                                AsyncImage(
                                                    model = album.artworkUri,
                                                    contentDescription = album.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = album.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.primaryText
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (album.tracks.isNotEmpty()) "${album.tracks.size} tracks" else "Album Release",
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    color = colors.secondaryText,
                                                    fontSize = 11.sp
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Singles & EPs
                    if (singlesAndEPs.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "Singles & Collaborations",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primaryText
                                ),
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                            )
                        }

                        items(singlesAndEPs.take(5)) { song ->
                            SongRowItem(
                                song = song,
                                isPlaying = false,
                                onSongClick = { onSongClick(song) },
                                onFavoriteToggle = { onFavoriteToggle(song) }
                            )
                        }
                    }

                    // Related Artists
                    item {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Fans Also Like",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = colors.primaryText
                            ),
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }

                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(relatedArtists) { relArtist ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(86.dp)
                                        .bouncyClick {
                                            onRelatedArtistClick(relArtist.name, relArtist.artworkUri)
                                        }
                                ) {
                                    com.example.ui.components.ArtistAvatarCircle(
                                        artistName = relArtist.name,
                                        initialArtwork = relArtist.artworkUri,
                                        size = 76.dp,
                                        borderColor = colors.divider
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = relArtist.name,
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
                }

                "Albums" -> {
                    if (albums.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isLoadingCatalog) "Loading albums..." else "No standalone albums found for this artist.",
                                    style = MaterialTheme.typography.bodyMedium.copy(color = colors.secondaryText)
                                )
                            }
                        }
                    } else {
                        items(albums, key = { "art_alb_${it.id}_${it.title}" }) { album ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .bouncyClick {
                                        if (onAlbumClick != null) {
                                            onAlbumClick(album)
                                        } else if (album.tracks.isNotEmpty()) {
                                            onSongClick(album.tracks.first())
                                        }
                                    },
                                color = colors.elevatedSurface
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(60.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    ) {
                                        AsyncImage(
                                            model = album.artworkUri,
                                            contentDescription = album.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = album.title,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primaryText
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (album.tracks.isNotEmpty()) "${album.tracks.size} songs • Official Release" else "Official Release",
                                            style = MaterialTheme.typography.bodySmall.copy(color = colors.secondaryText)
                                        )
                                    }
                                    IconButton(onClick = {
                                        if (album.tracks.isNotEmpty()) onPlayAll(album.tracks)
                                        else onAlbumClick?.invoke(album)
                                    }) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Play Album",
                                            tint = Color(0xFF1ED760)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                "Playlists" -> {
                    if (artistPlaylists.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isLoadingCatalog) "Loading public playlists..." else "No curated playlists available yet.",
                                    style = MaterialTheme.typography.bodyMedium.copy(color = colors.secondaryText)
                                )
                            }
                        }
                    } else {
                        items(artistPlaylists, key = { "art_pl_${it.playlist.id}_${it.playlist.name}" }) { bundle ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .bouncyClick {
                                        if (onPlaylistClick != null) {
                                            onPlaylistClick(bundle)
                                        } else if (bundle.tracks.isNotEmpty()) {
                                            onPlayAll(bundle.tracks)
                                        }
                                    },
                                color = colors.elevatedSurface
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(60.dp)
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
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bundle.playlist.name,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primaryText
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${bundle.tracks.size} songs • ${bundle.playlist.description}",
                                            style = MaterialTheme.typography.bodySmall.copy(color = colors.secondaryText),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { if (bundle.tracks.isNotEmpty()) onPlayAll(bundle.tracks) }) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Play Playlist",
                                            tint = Color(0xFF1ED760)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                "Discography" -> {
                    items(artistSongs, key = { "art_all_${it.id}" }) { song ->
                        SongRowItem(
                            song = song,
                            isPlaying = false,
                            onSongClick = { onSongClick(song) },
                            onFavoriteToggle = { onFavoriteToggle(song) }
                        )
                    }
                }

                "Biography" -> {
                    item {
                        when (val state = biographyState) {
                            is BiographyUiState.Idle, is BiographyUiState.Loading -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = colors.primaryAccent)
                                }
                            }
                            is BiographyUiState.Success -> {
                                Text(
                                    text = state.biography,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        color = colors.primaryText,
                                        lineHeight = 22.sp
                                    ),
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                            is BiographyUiState.Error -> {
                                Text(
                                    text = state.message,
                                    style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Back Button
        IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .padding(top = 40.dp, start = 16.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.5f))
                .testTag("artist_profile_back")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = Color.White
            )
        }
    }
}
