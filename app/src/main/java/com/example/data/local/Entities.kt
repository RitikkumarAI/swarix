package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "songs",
    indices = [
        Index("artist"),
        Index("genre"),
        Index("mood"),
        Index("language")
    ]
)
data class SongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val contentUri: String,
    val artworkUri: String,
    val genre: String,
    val mood: String,
    val lyrics: String,
    val isFavorite: Boolean,
    val playCount: Int,
    val dateAdded: Long,
    val isLocal: Boolean,
    val language: String = "",
    val subgenre: String = "",
    val bpm: Float? = null,
    val energy: Float? = null,
    val danceability: Float? = null,
    val acousticness: Float? = null,
    val instrumentalness: Float? = null,
    val valence: Float? = null,
    val loudnessDb: Float? = null,
    val releaseYear: Int? = null,
    val vocalStyle: String = "",
    val isAvailable: Boolean = true
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val coverUri: String,
    val createdAt: Long = System.currentTimeMillis(),
    val isSmart: Boolean = false
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("playlistId"), Index("songId")]
)
data class PlaylistSongCrossRef(
    val playlistId: Long,
    val songId: String,
    val orderPosition: Int = 0
)

@Entity(
    tableName = "playback_history",
    indices = [
        Index("songId"),
        Index("playedAt"),
        Index("sessionId")
    ]
)
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: String,
    val playedAt: Long = System.currentTimeMillis(),
    val durationListenedMs: Long = 0L,
    val completionPercent: Float = 0f,
    val isSkipped: Boolean = false,
    val source: String = "DIRECT",
    val userId: String = "local_user",
    val artistId: String = "",
    val startTimestamp: Long = 0L,
    val endTimestamp: Long = 0L,
    val sessionId: String = ""
)

@Entity(tableName = "equalizer_presets")
data class EqualizerPresetEntity(
    @PrimaryKey val name: String,
    val bandLevelsCsv: String,
    val bassBoost: Int,
    val virtualizer: Int,
    val isCustom: Boolean = false
)
@Entity(tableName = "search_queries")
data class SearchQueryEntity(
    @PrimaryKey val query: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "user_liked_songs",
    primaryKeys = ["userId", "songId"],
    indices = [Index("userId"), Index("songId")]
)
data class UserLikedSongEntity(
    val userId: String = "local_user",
    val songId: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "user_interactions",
    indices = [
        Index("userId", "timestamp"),
        Index("songId"),
        Index("artist"),
        Index("eventType")
    ]
)
data class UserInteractionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String = "local_user",
    val songId: String,
    val artist: String = "",
    val eventType: String,
    val weight: Float = 1.0f,
    val durationListenedMs: Long = 0L,
    val completionPercent: Float = 0f,
    val source: String = "DIRECT",
    val sessionId: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "song_transitions",
    primaryKeys = ["fromSongId", "toSongId"],
    indices = [Index("fromSongId"), Index("toSongId")]
)
data class SongTransitionEntity(
    val fromSongId: String,
    val toSongId: String,
    val transitionCount: Int = 1,
    val completionSum: Float = 0f,
    val skipCount: Int = 0,
    val lastTransitionAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "recommendation_feedback",
    indices = [Index("recommendedSongId"), Index("timestamp"), Index("action")]
)
data class RecommendationFeedbackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recommendationId: String = "",
    val seedSongId: String = "",
    val recommendedSongId: String,
    val action: String,
    val score: Double = 0.0,
    val filterMode: String = "ALL",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_disliked_songs", primaryKeys = ["userId", "songId"])
data class UserDislikedSongEntity(
    val userId: String = "local_user",
    val songId: String,
    val createdAt: Long = System.currentTimeMillis()
)
