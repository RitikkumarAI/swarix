package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SongEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        PlaybackHistoryEntity::class,
        EqualizerPresetEntity::class,
        SearchQueryEntity::class,
        UserLikedSongEntity::class,
        UserInteractionEntity::class,
        SongTransitionEntity::class,
        RecommendationFeedbackEntity::class,
        UserDislikedSongEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class SwarixDatabase : RoomDatabase() {

    abstract fun musicDao(): MusicDao

    companion object {
        @Volatile
        private var INSTANCE: SwarixDatabase? = null

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playback_history ADD COLUMN durationListenedMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN completionPercent REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN isSkipped INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN source TEXT NOT NULL DEFAULT 'DIRECT'")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Songs metadata & audio features columns + indices
                db.execSQL("ALTER TABLE songs ADD COLUMN language TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE songs ADD COLUMN subgenre TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE songs ADD COLUMN bpm REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN energy REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN danceability REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN acousticness REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN instrumentalness REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN valence REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN loudnessDb REAL")
                db.execSQL("ALTER TABLE songs ADD COLUMN releaseYear INTEGER")
                db.execSQL("ALTER TABLE songs ADD COLUMN vocalStyle TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE songs ADD COLUMN isAvailable INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_artist ON songs(artist)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_genre ON songs(genre)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_mood ON songs(mood)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_language ON songs(language)")

                // Playback history session & timestamp enrichment + indices
                db.execSQL("ALTER TABLE playback_history ADD COLUMN userId TEXT NOT NULL DEFAULT 'local_user'")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN artistId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN startTimestamp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN endTimestamp INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playback_history ADD COLUMN sessionId TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playback_history_songId ON playback_history(songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playback_history_playedAt ON playback_history(playedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_playback_history_sessionId ON playback_history(sessionId)")

                // User interactions table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS user_interactions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        userId TEXT NOT NULL,
                        songId TEXT NOT NULL,
                        artist TEXT NOT NULL,
                        eventType TEXT NOT NULL,
                        weight REAL NOT NULL,
                        durationListenedMs INTEGER NOT NULL,
                        completionPercent REAL NOT NULL,
                        source TEXT NOT NULL,
                        sessionId TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_user_interactions_userId_timestamp ON user_interactions(userId, timestamp)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_user_interactions_songId ON user_interactions(songId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_user_interactions_artist ON user_interactions(artist)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_user_interactions_eventType ON user_interactions(eventType)")

                // Sequential Markov song transitions table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS song_transitions (
                        fromSongId TEXT NOT NULL,
                        toSongId TEXT NOT NULL,
                        transitionCount INTEGER NOT NULL,
                        completionSum REAL NOT NULL,
                        skipCount INTEGER NOT NULL,
                        lastTransitionAt INTEGER NOT NULL,
                        PRIMARY KEY(fromSongId, toSongId)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_song_transitions_fromSongId ON song_transitions(fromSongId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_song_transitions_toSongId ON song_transitions(toSongId)")

                // Recommendation feedback & quality monitoring table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS recommendation_feedback (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        recommendationId TEXT NOT NULL,
                        seedSongId TEXT NOT NULL,
                        recommendedSongId TEXT NOT NULL,
                        action TEXT NOT NULL,
                        score REAL NOT NULL,
                        filterMode TEXT NOT NULL,
                        timestamp INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recommendation_feedback_recommendedSongId ON recommendation_feedback(recommendedSongId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recommendation_feedback_timestamp ON recommendation_feedback(timestamp)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recommendation_feedback_action ON recommendation_feedback(action)")

                // Disliked songs table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS user_disliked_songs (
                        userId TEXT NOT NULL,
                        songId TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        PRIMARY KEY(userId, songId)
                    )
                """.trimIndent())
            }
        }

        fun getDatabase(context: Context): SwarixDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SwarixDatabase::class.java,
                    "swarix_music.db"
                )
                    .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
