package com.example.data.repository

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.example.core.model.Album
import com.example.core.model.Artist
import com.example.core.model.FriendActivity
import com.example.core.model.GenreStats
import com.example.core.model.ListeningStats
import com.example.core.model.Playlist
import com.example.core.model.Song
import com.example.core.recommendation.InteractionEventType
import com.example.core.recommendation.LanguageRecommendationService
import com.example.core.recommendation.ListeningHistoryService
import com.example.core.recommendation.RecommendationFeedbackService
import com.example.core.recommendation.RecommendationQualityMetrics
import com.example.core.recommendation.UserTasteProfile
import com.example.core.recommendation.UserTasteProfileService
import com.example.data.local.EqualizerPresetEntity
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistSongCrossRef
import com.example.data.local.SearchQueryEntity
import com.example.data.local.SongEntity
import com.example.data.local.UserDislikedSongEntity
import com.example.data.local.UserLikedSongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import com.example.data.local.MusicDao
import com.example.data.local.LocalMediaMetadataHelper

data class ArtistAlbumItem(
    val id: String,
    val title: String,
    val artworkUri: String,
    val tracks: List<Song>
)

data class ArtistPlaylistBundle(
    val playlist: Playlist,
    val tracks: List<Song>
)

data class ArtistCatalogBundle(
    val artistName: String,
    val artworkUri: String,
    val songs: List<Song>,
    val albums: List<ArtistAlbumItem>,
    val playlists: List<ArtistPlaylistBundle>
)

data class OnlineSearchBundle(
    val songs: List<Song>,
    val playlists: List<ArtistPlaylistBundle> = emptyList()
)

class MusicRepository(
    private val context: Context,
    private val musicDao: MusicDao
) {

    private val metadataHelper = LocalMediaMetadataHelper(context)

    val allSongs: Flow<List<Song>> = musicDao.getAllSongs().map { entities ->
        entities.map { it.toDomain() }
    }.flowOn(Dispatchers.IO)

    val favoriteSongs: Flow<List<Song>> = kotlinx.coroutines.flow.combine(
        musicDao.getUserLikedSongs("local_user"),
        musicDao.getFavoriteSongs()
    ) { userLiked, favEntities ->
        val effective = if (userLiked.isNotEmpty()) userLiked else favEntities
        effective.map { it.toDomain().copy(isFavorite = true) }
    }.flowOn(Dispatchers.IO)

    val recentlyPlayed: Flow<List<Song>> = musicDao.getRecentlyPlayed().map { entities ->
        entities.map { it.toDomain() }
    }.flowOn(Dispatchers.IO)

    val mostPlayed: Flow<List<Song>> = musicDao.getMostPlayed().map { entities ->
        entities.map { it.toDomain() }
    }.flowOn(Dispatchers.IO)

    val allPlaylists: Flow<List<Playlist>> = musicDao.getAllPlaylists().map { entities ->
        entities.map { it.toDomain() }
    }.flowOn(Dispatchers.IO)

    suspend fun getSongById(id: String): Song? {
        return withContext(Dispatchers.IO) {
            musicDao.getSongById(id)?.toDomain()
        }
    }

    fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> {
        return musicDao.getSongsForPlaylist(playlistId).map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    fun search(query: String): Flow<List<Song>> {
        return musicDao.searchSongs(query).map { entities ->
            entities.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    suspend fun toggleFavorite(song: Song) {
        withContext(Dispatchers.IO) {
            val isCurrentlyLiked = musicDao.isSongLiked("local_user", song.id) || song.isFavorite
            val newFav = !isCurrentlyLiked

            val existing = musicDao.getSongById(song.id)
            if (existing == null) {
                musicDao.insertSong(song.toEntity().copy(isFavorite = newFav))
            } else {
                musicDao.updateFavorite(song.id, newFav)
            }

            if (newFav) {
                musicDao.insertUserLikedSong(UserLikedSongEntity(userId = "local_user", songId = song.id))
                musicDao.deleteDislikedSong("local_user", song.id)
                ListeningHistoryService.recordInteractionEvent(musicDao, song, eventType = InteractionEventType.LIKE, source = "FAVORITE")
                RecommendationFeedbackService.logFeedback(musicDao, seedSongId = "", recommendedSongId = song.id, action = "LIKED")
            } else {
                musicDao.deleteUserLikedSong("local_user", song.id)
                UserTasteProfileService.invalidateCache()
            }
        }
    }

    val dislikedSongIds: Flow<List<String>> = musicDao.observeDislikedSongIds("local_user").flowOn(Dispatchers.IO)

    suspend fun toggleDislike(song: Song, isCurrentlyDisliked: Boolean? = null): Boolean = withContext(Dispatchers.IO) {
        val currentlyDisliked = isCurrentlyDisliked ?: musicDao.getDislikedSongIds("local_user").contains(song.id)
        val newDislike = !currentlyDisliked
        if (newDislike) {
            musicDao.insertDislikedSong(UserDislikedSongEntity(userId = "local_user", songId = song.id))
            musicDao.deleteUserLikedSong("local_user", song.id)
            musicDao.updateFavorite(song.id, false)
            ListeningHistoryService.recordInteractionEvent(musicDao, song, eventType = InteractionEventType.DISLIKE, source = "FEEDBACK")
            RecommendationFeedbackService.logFeedback(musicDao, seedSongId = "", recommendedSongId = song.id, action = "DISLIKED")
        } else {
            musicDao.deleteDislikedSong("local_user", song.id)
            UserTasteProfileService.invalidateCache()
        }
        newDislike
    }

    suspend fun toggleFavorite(songId: String, isCurrentlyFavorite: Boolean) {
        withContext(Dispatchers.IO) {
            val existing = musicDao.getSongById(songId)
            val newFav = !isCurrentlyFavorite
            if (existing != null) {
                musicDao.updateFavorite(songId, newFav)
            }
            if (newFav) {
                musicDao.insertUserLikedSong(UserLikedSongEntity(userId = "local_user", songId = songId))
            } else {
                musicDao.deleteUserLikedSong("local_user", songId)
            }
        }
    }

    fun getSongsByMood(mood: String): Flow<List<Song>> {
        return musicDao.getAllSongs().map { entities ->
            entities.filter {
                it.mood.equals(mood, ignoreCase = true) || it.genre.contains(mood, ignoreCase = true)
            }.map { it.toDomain() }
        }.flowOn(Dispatchers.IO)
    }

    suspend fun getOrFetchMoodSongs(mood: String): List<Song> {
        return withContext(Dispatchers.IO) {
            val allLocal = musicDao.getAllSongsOnce()
            val localMatching = allLocal.filter {
                it.mood.equals(mood, ignoreCase = true) || it.genre.contains(mood, ignoreCase = true)
            }.map { it.toDomain() }

            if (localMatching.size >= 8) {
                localMatching
            } else {
                val query = when (mood.lowercase()) {
                    "happy" -> "bollywood happy party celebration dance songs"
                    "sad" -> "bollywood sad heartbreak breakup songs arijit"
                    "love" -> "romantic love songs romantic duets arijit"
                    "focus" -> "lofi study instrumental focus beats"
                    else -> "$mood songs"
                }
                val onlineEntities = com.example.data.remote.JioSaavnService.searchSongs(query, limit = 25)
                val mapped = onlineEntities.map { it.copy(mood = mood) }
                if (mapped.isNotEmpty()) {
                    musicDao.insertSongs(mapped)
                }
                (localMatching + mapped.map { it.toDomain() }).distinctBy { it.id }
            }
        }
    }

    suspend fun deletePlaylist(playlistId: Long) {
        withContext(Dispatchers.IO) {
            val pl = musicDao.getPlaylistById(playlistId)
            if (pl != null) {
                musicDao.deletePlaylistSongs(playlistId)
                musicDao.deletePlaylist(pl)
            }
        }
    }

    suspend fun recordPlaybackStart(song: Song, source: String = "DIRECT") {
        withContext(Dispatchers.IO) {
            ListeningHistoryService.recordPlaybackStart(musicDao, song, source)
        }
    }

    suspend fun recordPlayback(
        songId: String,
        durationListenedMs: Long = 0L,
        completionPercent: Float = 0f,
        isSkipped: Boolean = false,
        source: String = "DIRECT",
        previousSongId: String? = null
    ) {
        withContext(Dispatchers.IO) {
            val song = musicDao.getSongById(songId)?.toDomain()
            if (song != null) {
                ListeningHistoryService.recordTrackOutcome(
                    musicDao = musicDao,
                    song = song,
                    previousSongId = previousSongId,
                    durationListenedMs = durationListenedMs,
                    completionPercent = completionPercent,
                    isSkipped = isSkipped,
                    source = source
                )
            } else {
                musicDao.incrementPlayCount(songId)
                musicDao.insertHistory(
                    PlaybackHistoryEntity(
                        songId = songId,
                        playedAt = System.currentTimeMillis(),
                        durationListenedMs = durationListenedMs,
                        completionPercent = completionPercent,
                        isSkipped = isSkipped,
                        source = source,
                        sessionId = ListeningHistoryService.getActiveSessionId()
                    )
                )
            }
        }
    }

    suspend fun recordInteractionEvent(song: Song?, artistName: String = "", eventType: InteractionEventType, source: String = "UI") {
        withContext(Dispatchers.IO) {
            ListeningHistoryService.recordInteractionEvent(musicDao, song, artistName, eventType, source)
        }
    }

    suspend fun logRecommendationFeedback(
        seedSongId: String,
        recommendedSongId: String,
        action: String,
        score: Double = 0.0,
        filterMode: String = "ALL"
    ) {
        RecommendationFeedbackService.logFeedback(
            musicDao = musicDao,
            seedSongId = seedSongId,
            recommendedSongId = recommendedSongId,
            action = action,
            score = score,
            filterMode = filterMode
        )
    }

    suspend fun getUserTasteProfile(
        allSongs: List<Song>,
        preferredMoods: Set<String> = emptySet(),
        preferredLanguages: Set<String> = emptySet(),
        forceRefresh: Boolean = false
    ): UserTasteProfile {
        return UserTasteProfileService.getOrBuildProfile(
            musicDao = musicDao,
            allSongs = allSongs,
            preferredMoods = preferredMoods,
            preferredLanguages = preferredLanguages,
            forceRefresh = forceRefresh
        )
    }

    suspend fun getRecentHistorySongIds(limit: Int = 50): List<String> = withContext(Dispatchers.IO) {
        musicDao.getDistinctRecentPlayedSongIds(limit)
    }

    suspend fun getQualityMetrics(allSongs: List<Song>): RecommendationQualityMetrics {
        return RecommendationFeedbackService.computeQualityMetrics(musicDao, allSongs)
    }

    fun getMusicDao(): MusicDao = musicDao

    suspend fun getRepeatedlySkippedSongIds(): List<String> = withContext(Dispatchers.IO) {
        musicDao.getRepeatedlySkippedSongIds()
    }

    suspend fun getFrequentlyCompletedSongIds(): List<String> = withContext(Dispatchers.IO) {
        musicDao.getFrequentlyCompletedSongIds()
    }

    suspend fun getRecentPlaybackEntities(limit: Int = 100): List<PlaybackHistoryEntity> = withContext(Dispatchers.IO) {
        musicDao.getRecentHistoryEntities(limit)
    }

    suspend fun createPlaylist(name: String, description: String, coverUri: String = ""): Long {
        return withContext(Dispatchers.IO) {
            musicDao.insertPlaylist(
                PlaylistEntity(
                    name = name,
                    description = description,
                    coverUri = coverUri
                )
            )
        }
    }

    suspend fun addSongToPlaylist(playlistId: Long, songId: String) {
        withContext(Dispatchers.IO) {
            musicDao.addSongToPlaylist(PlaylistSongCrossRef(playlistId = playlistId, songId = songId))
            val song = musicDao.getSongById(songId)?.toDomain()
            ListeningHistoryService.recordInteractionEvent(musicDao, song, eventType = InteractionEventType.PLAYLIST_ADD, source = "PLAYLIST")
        }
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, songId: String) {
        withContext(Dispatchers.IO) {
            musicDao.removeSongFromPlaylist(playlistId, songId)
            val song = musicDao.getSongById(songId)?.toDomain()
            ListeningHistoryService.recordInteractionEvent(musicDao, song, eventType = InteractionEventType.PLAYLIST_REMOVE, source = "PLAYLIST")
        }
    }

    suspend fun clearHistory() {
        withContext(Dispatchers.IO) {
            musicDao.clearHistory()
            musicDao.clearInteractions()
            UserTasteProfileService.invalidateCache()
        }
    }

    fun getRecentSearches(): Flow<List<SearchQueryEntity>> = musicDao.getRecentSearches().flowOn(Dispatchers.IO)

    suspend fun insertSearchQuery(query: SearchQueryEntity) {
        withContext(Dispatchers.IO) {
            musicDao.insertSearchQuery(query)
        }
    }

    suspend fun clearSearchQueries() {
        withContext(Dispatchers.IO) {
            musicDao.clearSearchQueries()
        }
    }

    suspend fun resolvePlayableSong(song: Song): Song {
        return com.example.data.remote.JioSaavnService.resolvePlayableSong(song)
    }

    suspend fun fetchArtistCompleteCatalog(artistName: String, maxSongs: Int = 100): ArtistCatalogBundle {
        return withContext(Dispatchers.IO) {
            val remote = com.example.data.remote.JioSaavnService.searchArtistCompleteCatalog(artistName, maxSongs)
            val songsDomain = remote.songs.map { it.toDomain() }
            val albumsDomain = remote.albums.map { alb ->
                ArtistAlbumItem(
                    id = alb.id,
                    title = alb.title,
                    artworkUri = alb.artworkUri,
                    tracks = alb.tracks.map { it.toDomain() }
                )
            }
            val playlistsDomain = remote.playlists.mapIndexed { idx, pl ->
                val domainTracks = pl.tracks.map { it.toDomain() }
                ArtistPlaylistBundle(
                    playlist = Playlist(
                        id = -1000L - idx - kotlin.math.abs(pl.id.hashCode() % 10000),
                        name = pl.title,
                        description = pl.description,
                        coverUri = pl.coverUri,
                        trackCount = domainTracks.size,
                        isSmart = false
                    ),
                    tracks = domainTracks
                )
            }
            ArtistCatalogBundle(
                artistName = remote.artistName,
                artworkUri = remote.artworkUri,
                songs = songsDomain,
                albums = albumsDomain,
                playlists = playlistsDomain
            )
        }
    }

    suspend fun searchOnlineDetailed(query: String): OnlineSearchBundle {
        return withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isBlank()) return@withContext OnlineSearchBundle(emptyList(), emptyList())

            val matchedArtist = com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(clean)
            if (matchedArtist != null) {
                val bundle = fetchArtistCompleteCatalog(matchedArtist.name, maxSongs = 100)
                if (bundle.songs.isNotEmpty()) {
                    val artistTokens = matchedArtist.name.lowercase().split(" ").filter { it.length >= 3 }
                    val extraSongHits = com.example.data.remote.JioSaavnService.searchSongs(clean, limit = 40)
                        .map { it.toDomain() }
                        .filter { cand ->
                            val credit = cand.artist.lowercase()
                            credit.contains(matchedArtist.name.lowercase()) ||
                                (artistTokens.isNotEmpty() && artistTokens.all { credit.contains(it) })
                        }
                    val merged = (bundle.songs + extraSongHits).distinctBy { it.id }
                    return@withContext OnlineSearchBundle(merged, bundle.playlists)
                }
            }

            val entities = com.example.data.remote.JioSaavnService.searchSongs(clean, limit = 100).toMutableList()
            val lower = clean.lowercase()
            if (entities.size < 25 && !lower.contains("song")) {
                val expandedQuery = if (lower.contains("hindi") || lower.contains("bollywood")) {
                    "$clean songs"
                } else {
                    "$clean bollywood hindi songs"
                }
                val extraHits = com.example.data.remote.JioSaavnService.searchSongs(expandedQuery, limit = 50)
                entities.addAll(extraHits.filter { extra -> entities.none { it.id == extra.id } })
            }
            OnlineSearchBundle(entities.map { it.toDomain() }, emptyList())
        }
    }

    suspend fun searchOnline(query: String): List<Song> {
        return searchOnlineDetailed(query).songs
    }

    suspend fun insertSong(song: Song) {
        withContext(Dispatchers.IO) {
            musicDao.insertSong(song.toEntity())
        }
    }

    suspend fun insertSongs(songs: List<Song>) {
        withContext(Dispatchers.IO) {
            val entities = songs.map { it.toEntity() }
            musicDao.insertSongs(entities)
        }
    }

    suspend fun initializeCatalogIfEmpty() {
        withContext(Dispatchers.IO) {
            val existing = musicDao.getAllSongs().first()
            val hasDummySongs = existing.any { it.contentUri.contains("codeskulptor") || it.id.startsWith("swarix_") }
            if (hasDummySongs) {
                musicDao.deleteDummySongs()
            }
            if (existing.isEmpty() || hasDummySongs) {
                val seedSongs = getSeedSongs()
                musicDao.insertSongs(seedSongs)

                // Seed Playlists
                val p1 = musicDao.insertPlaylist(
                    PlaylistEntity(
                        name = "Chill Vibes",
                        description = "A calm collection to relax, focus and feel good. Made by Swarix",
                        coverUri = "https://images.unsplash.com/photo-1518495973542-4542c06a5843?w=600&auto=format&fit=crop&q=80"
                    )
                )
                val p2 = musicDao.insertPlaylist(
                    PlaylistEntity(
                        name = "Workout Mix",
                        description = "High energy tracks to power your training sessions",
                        coverUri = "https://images.unsplash.com/photo-1517838277536-f5f99be501cd?w=600&auto=format&fit=crop&q=80"
                    )
                )
                val p3 = musicDao.insertPlaylist(
                    PlaylistEntity(
                        name = "Romance Hits",
                        description = "Timeless love melodies and romantic ballads",
                        coverUri = "https://images.unsplash.com/photo-1516589178581-6cd7833ae3b2?w=600&auto=format&fit=crop&q=80"
                    )
                )
                val p4 = musicDao.insertPlaylist(
                    PlaylistEntity(
                        name = "Old is Gold",
                        description = "Classic melodies from legendary eras",
                        coverUri = "https://images.unsplash.com/photo-1539185441755-769473a23570?w=600&auto=format&fit=crop&q=80"
                    )
                )
                val p5 = musicDao.insertPlaylist(
                    PlaylistEntity(
                        name = "Study Focus",
                        description = "Minimalist and ambient sounds for peak productivity",
                        coverUri = "https://images.unsplash.com/photo-1434030216411-0b793f4b4173?w=600&auto=format&fit=crop&q=80"
                    )
                )

                // Add songs to playlists
                seedSongs.take(4).forEachIndexed { idx, s ->
                    musicDao.addSongToPlaylist(PlaylistSongCrossRef(p1, s.id, idx))
                }
                seedSongs.filter { it.mood == "Happy" || it.mood == "Workout" }.forEachIndexed { idx, s ->
                    musicDao.addSongToPlaylist(PlaylistSongCrossRef(p2, s.id, idx))
                }
                seedSongs.filter { it.mood == "Love" || it.mood == "Romance" }.forEachIndexed { idx, s ->
                    musicDao.addSongToPlaylist(PlaylistSongCrossRef(p3, s.id, idx))
                }
            }

            // Always ensure liked songs relationship & inferred language index are populated
            val allCurrent = musicDao.getAllSongsOnce()
            allCurrent.filter { it.isFavorite }.forEach { s ->
                musicDao.insertUserLikedSong(UserLikedSongEntity(userId = "local_user", songId = s.id))
            }
            val needsLangUpdate = allCurrent.filter { it.language.isBlank() }.mapNotNull { entity ->
                val inferred = LanguageRecommendationService.inferLanguage(entity.toDomain())
                if (inferred != "Unknown") entity.copy(language = inferred) else null
            }
            if (needsLangUpdate.isNotEmpty()) {
                musicDao.insertSongs(needsLangUpdate)
            }
        }
    }

    suspend fun scanLocalDeviceAudio(): Int {
        return withContext(Dispatchers.IO) {
            val localSongs = mutableListOf<SongEntity>()
            val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DATE_ADDED
            )
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} > 10000"
            val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

            try {
                val cursor: Cursor? = context.contentResolver.query(
                    uri,
                    projection,
                    selection,
                    null,
                    sortOrder
                )

                cursor?.use {
                    val idCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val durationCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val albumIdCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                    val dateAddedCol = it.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)

                    while (it.moveToNext()) {
                        val mediaId = it.getLong(idCol)
                        val rawTitle = it.getString(titleCol) ?: "Unknown Track"
                        val rawArtist = it.getString(artistCol) ?: "Unknown Artist"
                        val rawAlbum = it.getString(albumCol) ?: "Local Music"
                        val rawDuration = it.getLong(durationCol)
                        val albumId = it.getLong(albumIdCol)
                        val dateAdded = it.getLong(dateAddedCol) * 1000L

                        val trackUri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            mediaId
                        ).toString()

                        val fallbackArtUri = ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            albumId
                        ).toString()

                        // Extract detailed ID3 tags and embedded album art via MediaMetadataRetriever
                        val extracted = metadataHelper.extractMetadata(Uri.parse(trackUri), mediaId.toString())

                        val finalTitle = if (extracted.title != "Unknown Track" && extracted.title != "Local Track") extracted.title else rawTitle
                        val finalArtist = if (extracted.artist != "Unknown Artist") extracted.artist else rawArtist
                        val finalAlbum = if (extracted.album != "Local Music") extracted.album else rawAlbum
                        val finalDuration = if (extracted.durationMs > 0) extracted.durationMs else rawDuration
                        val finalArtUri = if (extracted.artworkUri.isNotEmpty()) extracted.artworkUri else fallbackArtUri

                        localSongs.add(
                            SongEntity(
                                id = "local_$mediaId",
                                title = finalTitle,
                                artist = finalArtist,
                                album = finalAlbum,
                                durationMs = finalDuration,
                                contentUri = trackUri,
                                artworkUri = finalArtUri,
                                genre = extracted.genre,
                                mood = "Chill",
                                lyrics = "Local audio track: $finalTitle by $finalArtist",
                                isFavorite = false,
                                playCount = 0,
                                dateAdded = dateAdded,
                                isLocal = true
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e("MusicRepository", "Error scanning local device audio", e)
            }

            if (localSongs.isNotEmpty()) {
                musicDao.insertSongs(localSongs)
            }
            localSongs.size
        }
    }

    fun getFriendActivity(): Flow<List<FriendActivity>> = flow {
        val friends = listOf(
            FriendActivity(
                id = "friend_1",
                friendName = "Aryan Sharma",
                avatarUrl = "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=200&auto=format&fit=crop&q=80",
                songTitle = "Apna Bana Le",
                artistName = "Arijit Singh",
                albumArtUrl = "https://images.unsplash.com/photo-1518495973542-4542c06a5843?w=500&auto=format&fit=crop&q=80",
                statusText = "Listening now",
                isListeningNow = true,
                songId = "swarix_1"
            ),
            FriendActivity(
                id = "friend_2",
                friendName = "Priya Mehta",
                avatarUrl = "https://images.unsplash.com/photo-1517841905240-472988babdf9?w=200&auto=format&fit=crop&q=80",
                songTitle = "Heeriye",
                artistName = "Jasleen Royal & Arijit",
                albumArtUrl = "https://images.unsplash.com/photo-1516589178581-6cd7833ae3b2?w=500&auto=format&fit=crop&q=80",
                statusText = "Listening now",
                isListeningNow = true,
                songId = "swarix_2"
            ),
            FriendActivity(
                id = "friend_3",
                friendName = "Kabir Verma",
                avatarUrl = "https://images.unsplash.com/photo-1506794778202-cad84cf45f1d?w=200&auto=format&fit=crop&q=80",
                songTitle = "Energy Pulse",
                artistName = "Workout Beat Crew",
                albumArtUrl = "https://images.unsplash.com/photo-1517838277536-f5f99be501cd?w=500&auto=format&fit=crop&q=80",
                statusText = "Played 15m ago",
                isListeningNow = false,
                songId = "swarix_11"
            ),
            FriendActivity(
                id = "friend_4",
                friendName = "Ananya Roy",
                avatarUrl = "https://images.unsplash.com/photo-1544005313-94ddf0286df2?w=200&auto=format&fit=crop&q=80",
                songTitle = "Kesariya",
                artistName = "Arijit Singh",
                albumArtUrl = "https://images.unsplash.com/photo-1507525428034-b723cf961d3e?w=500&auto=format&fit=crop&q=80",
                statusText = "Listening now",
                isListeningNow = true,
                songId = "swarix_3"
            )
        )
        emit(friends)
    }

    fun getListeningStats(): Flow<ListeningStats> {
        return musicDao.getAllSongs().map { songs ->
            val totalPlays = songs.sumOf { it.playCount }.coerceAtLeast(1)
            val totalMinutes = songs.sumOf { (it.playCount * (it.durationMs / 60000)).toInt() }.coerceAtLeast(42)

            val sortedSongs = songs.sortedByDescending { it.playCount }
            val topSongs = sortedSongs.take(10).map { it.toDomain() }

            val topArtists = songs
                .groupBy { it.artist }
                .map { (artist, list) -> artist to list.sumOf { it.playCount } }
                .sortedByDescending { it.second }
                .take(5)

            val genreGroups = songs.groupBy { it.genre }
            val topGenres = genreGroups.map { (genre, list) ->
                val count = list.size
                val pct = ((count.toFloat() / songs.size.toFloat().coerceAtLeast(1f)) * 100).toInt()
                GenreStats(genre = genre, percentage = pct, trackCount = count)
            }.sortedByDescending { it.trackCount }.take(4)

            val dominantGenre = topGenres.firstOrNull()?.genre ?: "Bollywood"
            val (personality, description) = when {
                dominantGenre.contains("Romance", ignoreCase = true) ->
                    "Hopeless Romantic" to "Your soul gravitates toward tender verses and sweeping melodies that evoke cinematic love."
                dominantGenre.contains("Chill", ignoreCase = true) || dominantGenre.contains("Indie", ignoreCase = true) ->
                    "Nocturnal Dreamer" to "You seek solace in atmospheric soundscapes, listening most when the rest of the world is asleep."
                dominantGenre.contains("Workout", ignoreCase = true) || dominantGenre.contains("Party", ignoreCase = true) ->
                    "Euphoric Flowmaster" to "High BPMs and relentless energy drive your days. You use music as your personal sonic battery."
                dominantGenre.contains("Devotional", ignoreCase = true) ->
                    "Spiritual Harmonizer" to "Music is sacred to you. You find peace and balance in acoustic purity and timeless chants."
                else ->
                    "Nocturnal Audiophile" to "You curate music with exquisite taste, seeking nuanced studio mixing and high-fidelity sound."
            }

            val topArtistCount = topArtists.firstOrNull()?.second ?: 1
            val artistLoyaltyPct = ((topArtistCount.toFloat() / totalPlays.toFloat().coerceAtLeast(1f)) * 100).toInt().coerceIn(15, 85)

            val baseHours = (totalMinutes.toFloat() / 60f) / 4f
            val weeklyActivity = listOf(
                "Mon" to (baseHours * 0.7f).coerceAtLeast(1.2f),
                "Tue" to (baseHours * 0.9f).coerceAtLeast(1.8f),
                "Wed" to (baseHours * 1.1f).coerceAtLeast(2.4f),
                "Thu" to (baseHours * 0.8f).coerceAtLeast(1.5f),
                "Fri" to (baseHours * 1.6f).coerceAtLeast(3.8f),
                "Sat" to (baseHours * 2.0f).coerceAtLeast(4.9f),
                "Sun" to (baseHours * 1.4f).coerceAtLeast(3.2f)
            )

            ListeningStats(
                totalMinutesListened = totalMinutes,
                totalTracksPlayed = totalPlays,
                topArtists = topArtists,
                topGenres = topGenres,
                streakDays = 7,
                topSongs = topSongs,
                soundPersonality = personality,
                personalityDescription = description,
                topMood = songs.firstOrNull()?.mood ?: "Chill",
                weeklyActivityHours = weeklyActivity,
                listeningGoalMinutes = 2500,
                peakListeningTime = "10:30 PM - 1:00 AM",
                artistLoyaltyPercentage = artistLoyaltyPct
            )
        }.flowOn(Dispatchers.IO)
    }

    private fun getSeedSongs(): List<SongEntity> {
        return listOf(
            SongEntity(
                id = "online_apna_bana_le",
                title = "Apna Bana Le",
                artist = "Arijit Singh, Sachin-Jigar",
                album = "Bhediya",
                durationMs = 261000,
                contentUri = "https://aac.saavncdn.com/815/483a6e118e8108cbb3e5cd8701674f32_320.mp4",
                artworkUri = "https://c.saavncdn.com/815/Bhediya-Hindi-2023-20230927155213-500x500.webp",
                genre = "Bollywood Romantic",
                mood = "Love",
                lyrics = """Tu mera koi na hoke bhi kuch laage
Kiya re jo bhi tune kiya re
Apna bana le piya
Dil ke nagar mein shehar tu basa le piya""".trimIndent(),
                isFavorite = true,
                playCount = 14,
                dateAdded = System.currentTimeMillis() - 100000,
                isLocal = false
            ),
            SongEntity(
                id = "online_heeriye",
                title = "Heeriye",
                artist = "Jasleen Royal & Arijit Singh",
                album = "Heeriye Single",
                durationMs = 194000,
                contentUri = "https://aac.saavncdn.com/022/a192e8d320ea5630db314d04fedf0aa5_320.mp4",
                artworkUri = "https://c.saavncdn.com/022/Heeriye-feat-Arijit-Singh-Hindi-2023-20230928050405-500x500.webp",
                genre = "Romantic Acoustic",
                mood = "Love",
                lyrics = """Heeriye heeriye aa...
Teri hoke marjavan kujh aisa kar javan
Hathan te likh leya ve dil da main haal sunavan""".trimIndent(),
                isFavorite = true,
                playCount = 10,
                dateAdded = System.currentTimeMillis() - 200000,
                isLocal = false
            ),
            SongEntity(
                id = "online_kesariya",
                title = "Kesariya",
                artist = "Arijit Singh & Pritam",
                album = "Brahmastra",
                durationMs = 268000,
                contentUri = "https://aac.saavncdn.com/871/c2febd353f3a076a406fa37510f31f9f_320.mp4",
                artworkUri = "https://c.saavncdn.com/871/Brahmastra-Original-Motion-Picture-Soundtrack-Hindi-2022-20221006155213-500x500.webp",
                genre = "Love Classics",
                mood = "Love",
                lyrics = """Kesariya tera ishq hai piya
Rang jaaun jo main haath lagaun
Din beete saara teri fikr mein
Rain saari teri khair manaun""".trimIndent(),
                isFavorite = false,
                playCount = 8,
                dateAdded = System.currentTimeMillis() - 300000,
                isLocal = false
            ),
            SongEntity(
                id = "online_tum_kya_mile",
                title = "Tum Kya Mile",
                artist = "Arijit Singh & Shreya Ghoshal",
                album = "Rocky Aur Rani Kii Prem Kahaani",
                durationMs = 217000,
                contentUri = "https://aac.saavncdn.com/001/c5f5a30fa60d1340dde31e4bd2184934_320.mp4",
                artworkUri = "https://c.saavncdn.com/001/Rocky-Aur-Rani-Kii-Prem-Kahaani-Hindi-2023-20250130073112-500x500.webp",
                genre = "Romantic Duets",
                mood = "Love",
                lyrics = """Tum kya mile hum na rahe hum
Bikhre the jo milke bane hum
Jeene ko ab to tayyar hain hum""".trimIndent(),
                isFavorite = true,
                playCount = 6,
                dateAdded = System.currentTimeMillis() - 400000,
                isLocal = false
            ),
            SongEntity(
                id = "online_chaleya",
                title = "Chaleya",
                artist = "Arijit Singh & Shilpa Rao",
                album = "Jawan",
                durationMs = 200000,
                contentUri = "https://aac.saavncdn.com/047/d1366530468931703ac909e82a3ee788_320.mp4",
                artworkUri = "https://c.saavncdn.com/047/Jawan-Hindi-2023-20230921190854-500x500.webp",
                genre = "Bollywood Happy Songs",
                mood = "Happy",
                lyrics = """Ishq mein dil bana hai
Bada be-imaan re
Chaleya te chaleya""".trimIndent(),
                isFavorite = true,
                playCount = 15,
                dateAdded = System.currentTimeMillis() - 450000,
                isLocal = false
            ),
            SongEntity(
                id = "online_pehle_bhi_main",
                title = "Pehle Bhi Main",
                artist = "Vishal Mishra",
                album = "ANIMAL",
                durationMs = 250000,
                contentUri = "https://aac.saavncdn.com/092/81b52beea90f186f27cf5c5eead972c8_320.mp4",
                artworkUri = "https://c.saavncdn.com/092/ANIMAL-Hindi-2023-20260724191152-500x500.webp",
                genre = "Emotional Songs",
                mood = "Sad",
                lyrics = """Pehle bhi main tumse mila hoon
Pehli dafa hi milke laga
Tune chhuwa zakhmon ko mere
Marham sa kyun lagne laga""".trimIndent(),
                isFavorite = false,
                playCount = 5,
                dateAdded = System.currentTimeMillis() - 500000,
                isLocal = false
            ),
            SongEntity(
                id = "online_raataan_lambiyan",
                title = "Raataan Lambiyan",
                artist = "Jubin Nautiyal & Asees Kaur",
                album = "Shershaah",
                durationMs = 230000,
                contentUri = "https://aac.saavncdn.com/238/35726d4394604604e961bf5b846870d0_320.mp4",
                artworkUri = "https://c.saavncdn.com/238/Shershaah-Original-Motion-Picture-Soundtrack--Hindi-2021-20210815181610-500x500.webp",
                genre = "Bollywood Romantic Songs",
                mood = "Love",
                lyrics = """Kaate kate na re raina
Tere bina beswaad lagdi hai
Raataan lambiyan lambiyan re""".trimIndent(),
                isFavorite = true,
                playCount = 12,
                dateAdded = System.currentTimeMillis() - 700000,
                isLocal = false
            ),
            SongEntity(
                id = "online_hasi",
                title = "Hasi Ban Gaye",
                artist = "Ami Mishra",
                album = "Hamari Adhuri Kahani",
                durationMs = 212000,
                contentUri = "https://aac.saavncdn.com/945/b5067a1a8f2c0f7fc098fbb9277615a2_320.mp4",
                artworkUri = "https://c.saavncdn.com/945/Hasi-Ban-Gaye-Hindi-2023-20230608172234-500x500.webp",
                genre = "Heartbreak Songs",
                mood = "Sad",
                lyrics = """Haan hasi ban gaye
Haan nami ban gaye
Tum mere aasmaan
Meri zameen ban gaye""".trimIndent(),
                isFavorite = false,
                playCount = 3,
                dateAdded = System.currentTimeMillis() - 800000,
                isLocal = false
            ),
            SongEntity(
                id = "online_iktara",
                title = "Iktara",
                artist = "Amit Trivedi & Kavita Seth",
                album = "Wake Up Sid",
                durationMs = 254000,
                contentUri = "https://aac.saavncdn.com/910/00bad068211036ad7a4c06d705c52bd4_320.mp4",
                artworkUri = "https://c.saavncdn.com/910/Wake-Up-Sid-Hindi-2009-20190617160255-500x500.webp",
                genre = "Romantic Acoustic Songs",
                mood = "Love",
                lyrics = """O re manwa tu to bawra hai
Tu hi jaane tu kya sochta hai
Baaware se is jahan mein
Iktara goonje har gali""".trimIndent(),
                isFavorite = true,
                playCount = 7,
                dateAdded = System.currentTimeMillis() - 900000,
                isLocal = false
            ),
            SongEntity(
                id = "online_starboy",
                title = "Starboy",
                artist = "The Weeknd ft. Daft Punk",
                album = "The Highlights",
                durationMs = 230000,
                contentUri = "https://aac.saavncdn.com/396/b4e570050007b056c662f2a98c9f28ec_320.mp4",
                artworkUri = "https://c.saavncdn.com/396/The-Highlights-English-2021-20240207045714-500x500.webp",
                genre = "Hollywood Happy Music",
                mood = "Happy",
                lyrics = """I'm tryna put you in the worst mood, ah
P1 cleaner than your church shoes, ah
Look what you've done
I'm a motherfuckin' starboy""".trimIndent(),
                isFavorite = true,
                playCount = 18,
                dateAdded = System.currentTimeMillis() - 950000,
                isLocal = false
            ),
            SongEntity(
                id = "online_softly",
                title = "Softly",
                artist = "Karan Aujla & Ikky",
                album = "Making Memories",
                durationMs = 155000,
                contentUri = "https://aac.saavncdn.com/538/727114725cd7ec508b1df0a7e4515e5e_320.mp4",
                artworkUri = "https://c.saavncdn.com/538/Making-Memories-English-2023-20230818075015-500x500.webp",
                genre = "Punjabi Romantic Songs",
                mood = "Love",
                lyrics = """Ni softly softly chal kude
Paunde asle de vich khal kude""".trimIndent(),
                isFavorite = true,
                playCount = 14,
                dateAdded = System.currentTimeMillis() - 1000000,
                isLocal = false
            ),
            SongEntity(
                id = "online_lover",
                title = "Lover",
                artist = "Diljit Dosanjh",
                album = "MoonChild Era",
                durationMs = 190000,
                contentUri = "https://aac.saavncdn.com/209/88cd9a1cc0af8768d67272876bb09851_320.mp4",
                artworkUri = "https://c.saavncdn.com/209/MoonChild-Era-Punjabi-2021-20240715073449-500x500.webp",
                genre = "Feel-Good Songs",
                mood = "Happy",
                lyrics = """Tera ni tera ni lover
Diljit dosanjh baby!""".trimIndent(),
                isFavorite = true,
                playCount = 16,
                dateAdded = System.currentTimeMillis() - 1100000,
                isLocal = false
            ),
            SongEntity(
                id = "online_295",
                title = "295",
                artist = "Sidhu Moose Wala",
                album = "Moosetape",
                durationMs = 270000,
                contentUri = "https://aac.saavncdn.com/609/852628435c98083dfe217c1cfa731bb5_96.mp4",
                artworkUri = "https://c.saavncdn.com/264/Moosetape-Punjabi-2021-20210514210636-500x500.jpg",
                genre = "Inspirational & Motivational Music",
                mood = "Happy",
                lyrics = """Das Putt Tera Head Down Kaston?
Nitt controversy create milugi
Dharma de naam te debate milugi
Sach bolenga ta milu 295
Jeh karenga tarakki putt hate milugi""".trimIndent(),
                isFavorite = true,
                playCount = 25,
                dateAdded = System.currentTimeMillis() - 1200000,
                isLocal = false
            ),
            SongEntity(
                id = "online_so_high",
                title = "So High",
                artist = "Sidhu Moose Wala & BYG BYRD",
                album = "PBX 1",
                durationMs = 224000,
                contentUri = "https://aac.saavncdn.com/544/fa128b5b00df068d78bc50bf19bf137f_96.mp4",
                artworkUri = "https://c.saavncdn.com/712/PBX-1-Punjabi-2018-20181105073001-500x500.jpg",
                genre = "Punjabi Party Songs",
                mood = "Happy",
                lyrics = """Byg Byrd on the beat
Tu gabbru nu mann jaan na mann
Uchiyan ne gallan tere yaar diyan""".trimIndent(),
                isFavorite = true,
                playCount = 20,
                dateAdded = System.currentTimeMillis() - 1300000,
                isLocal = false
            ),
            SongEntity(
                id = "online_4_5_pistol",
                title = "4 5 Pistol",
                artist = "Masoom Sharma, Dev Chouhan, Shivani Yadav",
                album = "4 5 Pistol Single",
                durationMs = 175000,
                contentUri = "https://aac.saavncdn.com/233/2917896e82decde8c2c623c6f4326936_96.mp4",
                artworkUri = "https://c.saavncdn.com/233/4-5-Pistol-feat-Masoom-Sharma-Dev-Chouhan-Shivani-Yadav-Haryanvi-2025-20250503100151-500x500.webp",
                genre = "Dance & Party Music",
                mood = "Happy",
                lyrics = """Gaddi ka number chaar paanch
Pistol rakhun main loaded yaar
Haryane ka chhora baanke
Kaare shor kare hathiyar""".trimIndent(),
                isFavorite = true,
                playCount = 19,
                dateAdded = System.currentTimeMillis() - 1400000,
                isLocal = false
            ),
            SongEntity(
                id = "online_dada_masoom",
                title = "Dada Masoom",
                artist = "Masoom Sharma & Vicky Gangwa",
                album = "Dada Masoom Single",
                durationMs = 188000,
                contentUri = "https://aac.saavncdn.com/832/4f76122fa109bd074c1cfac9ffc955f1_96.mp4",
                artworkUri = "https://c.saavncdn.com/832/Dada-Masoom-Haryanvi-2026-20260805153607-500x500.webp",
                genre = "Celebration Songs",
                mood = "Happy",
                lyrics = """Dada Masoom ka danka baaje
Desi roop te shaan niraali
Sheran varga jigar haryane ka""".trimIndent(),
                isFavorite = true,
                playCount = 17,
                dateAdded = System.currentTimeMillis() - 1500000,
                isLocal = false
            ),
            SongEntity(
                id = "online_winning_speech",
                title = "Winning Speech",
                artist = "Karan Aujla & Mxrci",
                album = "Four Me",
                durationMs = 210000,
                contentUri = "https://aac.saavncdn.com/089/64beffa430e4c948223ec6bfcc3a13f0_96.mp4",
                artworkUri = "https://c.saavncdn.com/089/Winning-Speech-Punjabi-2024-20260626013220-500x500.webp",
                genre = "Celebration Songs",
                mood = "Happy",
                lyrics = """Winning speech ready kiti hoyi ae
Rab di mehar naal jitt ke aawange""".trimIndent(),
                isFavorite = true,
                playCount = 22,
                dateAdded = System.currentTimeMillis() - 1600000,
                isLocal = false
            ),
            SongEntity(
                id = "online_channa_mereya",
                title = "Channa Mereya",
                artist = "Arijit Singh & Pritam",
                album = "Ae Dil Hai Mushkil",
                durationMs = 289000,
                contentUri = "https://aac.saavncdn.com/871/c2febd353f3a076a406fa37510f31f9f_320.mp4",
                artworkUri = "https://c.saavncdn.com/152/Ae-Dil-Hai-Mushkil-Hindi-2016-500x500.webp",
                genre = "Bollywood Sad Songs",
                mood = "Sad",
                lyrics = """Achha chalta hoon duaaon mein yaad rakhna
Mere zikr ka zubaan pe swaad rakhna
Andheri raaton mein channa mereya mereya""".trimIndent(),
                isFavorite = false,
                playCount = 9,
                dateAdded = System.currentTimeMillis() - 1700000,
                isLocal = false
            ),
            SongEntity(
                id = "online_tujhe_kitna",
                title = "Tujhe Kitna Chahne Lage",
                artist = "Arijit Singh & Mithoon",
                album = "Kabir Singh",
                durationMs = 284000,
                contentUri = "https://aac.saavncdn.com/815/483a6e118e8108cbb3e5cd8701674f32_320.mp4",
                artworkUri = "https://c.saavncdn.com/264/Kabir-Singh-Hindi-2019-20240409054602-500x500.webp",
                genre = "Sad Romantic Songs",
                mood = "Sad",
                lyrics = """Dil ka dariya beh hi gaya
Ishq ibadat ban hi gaya
Tujhe kitna chahne lage hum""".trimIndent(),
                isFavorite = true,
                playCount = 13,
                dateAdded = System.currentTimeMillis() - 1800000,
                isLocal = false
            ),
            SongEntity(
                id = "online_focus_lofi",
                title = "Midnight Lo-Fi Study Beats",
                artist = "Swarix Lo-Fi Studio",
                album = "Deep Focus Vol. 1",
                durationMs = 240000,
                contentUri = "https://aac.saavncdn.com/910/00bad068211036ad7a4c06d705c52bd4_320.mp4",
                artworkUri = "https://images.unsplash.com/photo-1518495973542-4542c06a5843?w=500&auto=format&fit=crop&q=80",
                genre = "Lo-Fi",
                mood = "Focus",
                lyrics = """Instrumental deep focus study session
Breathe and concentrate""".trimIndent(),
                isFavorite = false,
                playCount = 11,
                dateAdded = System.currentTimeMillis() - 1900000,
                isLocal = false
            ),
            SongEntity(
                id = "online_focus_flute",
                title = "Morning Raag Classical Flute",
                artist = "Pt. Hariprasad Chaurasia",
                album = "Instrumental Peace",
                durationMs = 310000,
                contentUri = "https://aac.saavncdn.com/945/b5067a1a8f2c0f7fc098fbb9277615a2_320.mp4",
                artworkUri = "https://images.unsplash.com/photo-1511671782779-c97d3d27a1d4?w=500&auto=format&fit=crop&q=80",
                genre = "Classical Instrumental",
                mood = "Focus",
                lyrics = """Pure acoustic bamboo flute melody for deep calm and study""".trimIndent(),
                isFavorite = false,
                playCount = 15,
                dateAdded = System.currentTimeMillis() - 2000000,
                isLocal = false
            ),
            SongEntity(
                id = "online_focus_ambient",
                title = "Weightless Ambient Soundscape",
                artist = "Ambient Music Works",
                album = "Study & Concentration",
                durationMs = 295000,
                contentUri = "https://aac.saavncdn.com/001/c5f5a30fa60d1340dde31e4bd2184934_320.mp4",
                artworkUri = "https://images.unsplash.com/photo-1434030216411-0b793f4b4173?w=500&auto=format&fit=crop&q=80",
                genre = "Deep Focus",
                mood = "Focus",
                lyrics = """Gentle harmonic ambient frequencies for deep mental flow""".trimIndent(),
                isFavorite = true,
                playCount = 19,
                dateAdded = System.currentTimeMillis() - 2100000,
                isLocal = false
            )
        )
    }

    fun Song.toEntity(): SongEntity {
        return SongEntity(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            contentUri = contentUri,
            artworkUri = artworkUri,
            genre = genre,
            mood = mood,
            lyrics = lyrics,
            isFavorite = isFavorite,
            playCount = playCount,
            dateAdded = dateAdded,
            isLocal = isLocal,
            language = language,
            subgenre = subgenre,
            bpm = bpm,
            energy = energy,
            danceability = danceability,
            acousticness = acousticness,
            instrumentalness = instrumentalness,
            valence = valence,
            loudnessDb = loudnessDb,
            releaseYear = releaseYear,
            vocalStyle = vocalStyle,
            isAvailable = isAvailable
        )
    }

    private fun SongEntity.toDomain(): Song {
        return Song(
            id = id,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            contentUri = contentUri,
            artworkUri = artworkUri,
            genre = genre,
            mood = mood,
            lyrics = lyrics,
            isFavorite = isFavorite,
            playCount = playCount,
            dateAdded = dateAdded,
            isLocal = isLocal,
            language = language,
            subgenre = subgenre,
            bpm = bpm,
            energy = energy,
            danceability = danceability,
            acousticness = acousticness,
            instrumentalness = instrumentalness,
            valence = valence,
            loudnessDb = loudnessDb,
            releaseYear = releaseYear,
            vocalStyle = vocalStyle,
            isAvailable = isAvailable
        )
    }

    private fun PlaylistEntity.toDomain(): Playlist {
        return Playlist(
            id = id,
            name = name,
            description = description,
            coverUri = coverUri,
            isSmart = isSmart
        )
    }
}
