package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import com.example.data.local.SearchQueryEntity

@Dao
interface MusicDao {

    // Songs
    @Query("SELECT * FROM songs ORDER BY dateAdded DESC")
    fun getAllSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE isFavorite = 1 ORDER BY dateAdded DESC")
    fun getFavoriteSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE mood = :mood ORDER BY dateAdded DESC")
    fun getSongsByMood(mood: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE isLocal = 1 ORDER BY title ASC")
    fun getLocalSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE id = :songId LIMIT 1")
    suspend fun getSongById(songId: String): SongEntity?

    @Query("SELECT * FROM songs WHERE title LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%' OR album LIKE '%' || :query || '%'")
    fun searchSongs(query: String): Flow<List<SongEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSong(song: SongEntity)

    @Update
    suspend fun updateSong(song: SongEntity)

    @Query("UPDATE songs SET isFavorite = :isFavorite WHERE id = :songId")
    suspend fun updateFavorite(songId: String, isFavorite: Boolean)

    @Query("UPDATE songs SET genre = :genre, mood = :mood WHERE id = :songId")
    suspend fun updateSongMetadata(songId: String, genre: String, mood: String)

    @Query("SELECT * FROM songs")
    suspend fun getAllSongsOnce(): List<SongEntity>

    @Query("UPDATE songs SET playCount = playCount + 1 WHERE id = :songId")
    suspend fun incrementPlayCount(songId: String)

    @Query("DELETE FROM songs WHERE contentUri LIKE '%codeskulptor%' OR id LIKE 'swarix_%'")
    suspend fun deleteDummySongs()

    @Query("DELETE FROM songs WHERE contentUri LIKE '%audio-ssl.itunes.apple.com%' OR contentUri LIKE '%preview.saavncdn.com%' OR contentUri LIKE '%_p.mp4%' OR id LIKE 'itunes_%' OR (isLocal = 0 AND durationMs > 0 AND durationMs < 60000)")
    suspend fun deletePreviewAndInvalidStreams()

    @Query("DELETE FROM songs WHERE id = :songId")
    suspend fun deleteSongById(songId: String)

    // Playlists
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: Long): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun deletePlaylistSongs(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSongToPlaylist(crossRef: PlaylistSongCrossRef)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: String)

    @Query("""
        SELECT s.* FROM songs s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.orderPosition ASC
    """)
    fun getSongsForPlaylist(playlistId: Long): Flow<List<SongEntity>>

    // Playback History
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: PlaybackHistoryEntity)

    @Query("""
        SELECT s.* FROM songs s
        INNER JOIN (
            SELECT songId, MAX(playedAt) as maxPlayed
            FROM playback_history
            GROUP BY songId
            ORDER BY maxPlayed DESC
            LIMIT 20
        ) h ON s.id = h.songId
        ORDER BY h.maxPlayed DESC
    """)
    fun getRecentlyPlayed(): Flow<List<SongEntity>>

    @Query("SELECT * FROM playback_history ORDER BY playedAt DESC LIMIT :limit")
    suspend fun getRecentHistoryEntities(limit: Int = 100): List<PlaybackHistoryEntity>

    @Query("SELECT songId FROM playback_history WHERE isSkipped = 1 GROUP BY songId HAVING COUNT(*) >= 2")
    suspend fun getRepeatedlySkippedSongIds(): List<String>

    @Query("SELECT songId FROM playback_history WHERE completionPercent >= 0.85 GROUP BY songId HAVING COUNT(*) >= 2")
    suspend fun getFrequentlyCompletedSongIds(): List<String>

    @Query("SELECT * FROM songs ORDER BY playCount DESC LIMIT 20")
    fun getMostPlayed(): Flow<List<SongEntity>>

    @Query("DELETE FROM playback_history")
    suspend fun clearHistory()

    // Equalizer Presets
    @Query("SELECT * FROM equalizer_presets")
    fun getAllPresets(): Flow<List<EqualizerPresetEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPreset(preset: EqualizerPresetEntity)

    @Query("DELETE FROM equalizer_presets WHERE name = :name")
    suspend fun deletePreset(name: String)

    // Search Queries
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSearchQuery(query: SearchQueryEntity)

    @Query("SELECT * FROM search_queries ORDER BY timestamp DESC LIMIT 10")
    fun getRecentSearches(): Flow<List<SearchQueryEntity>>

    @Query("DELETE FROM search_queries")
    suspend fun clearSearchQueries()

    // User Liked Songs Relationship
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUserLikedSong(likedSong: UserLikedSongEntity): Long

    @Query("DELETE FROM user_liked_songs WHERE userId = :userId AND songId = :songId")
    suspend fun deleteUserLikedSong(userId: String, songId: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM user_liked_songs WHERE userId = :userId AND songId = :songId LIMIT 1)")
    suspend fun isSongLiked(userId: String, songId: String): Boolean

    @Query("""
        SELECT s.* FROM songs s
        INNER JOIN user_liked_songs uls ON s.id = uls.songId
        WHERE uls.userId = :userId
        ORDER BY uls.createdAt DESC
    """)
    fun getUserLikedSongs(userId: String): Flow<List<SongEntity>>

    // User Interactions
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertInteraction(interaction: UserInteractionEntity)

    @Query("SELECT * FROM user_interactions WHERE userId = :userId ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentInteractions(userId: String = "local_user", limit: Int = 500): List<UserInteractionEntity>

    @Query("DELETE FROM user_interactions")
    suspend fun clearInteractions()

    // Disliked Songs
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDislikedSong(disliked: UserDislikedSongEntity)

    @Query("DELETE FROM user_disliked_songs WHERE userId = :userId AND songId = :songId")
    suspend fun deleteDislikedSong(userId: String, songId: String)

    @Query("SELECT songId FROM user_disliked_songs WHERE userId = :userId")
    suspend fun getDislikedSongIds(userId: String = "local_user"): List<String>

    @Query("SELECT songId FROM user_disliked_songs WHERE userId = :userId")
    fun observeDislikedSongIds(userId: String = "local_user"): Flow<List<String>>

    // Sequential Song Transitions
    @Query("SELECT * FROM song_transitions WHERE fromSongId = :fromSongId AND toSongId = :toSongId LIMIT 1")
    suspend fun getTransition(fromSongId: String, toSongId: String): SongTransitionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransition(transition: SongTransitionEntity)

    @Query("SELECT * FROM song_transitions WHERE fromSongId = :fromSongId ORDER BY transitionCount DESC LIMIT :limit")
    suspend fun getNextTransitionsForSong(fromSongId: String, limit: Int = 25): List<SongTransitionEntity>

    @Query("SELECT * FROM song_transitions ORDER BY lastTransitionAt DESC LIMIT :limit")
    suspend fun getAllRecentTransitions(limit: Int = 500): List<SongTransitionEntity>

    // Recommendation Feedback & Quality Telemetry
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecommendationFeedback(feedback: RecommendationFeedbackEntity)

    @Query("SELECT * FROM recommendation_feedback ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentRecommendationFeedback(limit: Int = 500): List<RecommendationFeedbackEntity>

    // Batch / Co-occurrence helpers
    @Query("SELECT * FROM playlist_songs")
    suspend fun getAllPlaylistCrossRefs(): List<PlaylistSongCrossRef>

    @Query("SELECT DISTINCT songId FROM playback_history ORDER BY playedAt DESC LIMIT :limit")
    suspend fun getDistinctRecentPlayedSongIds(limit: Int = 50): List<String>

    @Query("SELECT * FROM songs WHERE language = :language AND isAvailable = 1 LIMIT :limit")
    suspend fun getSongsByLanguageOnce(language: String, limit: Int = 100): List<SongEntity>
}
