package com.example.core.recommendation

import com.example.core.model.Song
import com.example.data.local.MusicDao
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.SongTransitionEntity
import com.example.data.local.UserInteractionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Accurate Listening History & Interaction Telemetry Service.
 *
 * Guarantees:
 * 1. Deduplication across rapid ExoPlayer callbacks / API retries / UI re-renders.
 * 2. Minimum listening duration threshold before incrementing play count / counting as a real play.
 * 3. Separate tracking of Search Queries vs Playback History vs Liked Songs vs Disliked Songs.
 * 4. Sequential Markov transition updates (Song A -> Song B) with completion/skip weights.
 */
object ListeningHistoryService {

    private const val MIN_MEANINGFUL_PLAY_MS = 5_000L
    private const val MIN_SKIP_DETECTION_MS = 1_500L
    private const val DEDUP_WINDOW_MS = 3_000L

    @Volatile
    private var currentSessionId: String = UUID.randomUUID().toString()

    @Volatile
    private var lastPlayedSongId: String? = null

    @Volatile
    private var lastPlaybackStartAtMs: Long = 0L

    @Volatile
    private var lastRecordedEndSongId: String? = null

    @Volatile
    private var lastRecordedEndAtMs: Long = 0L

    fun startNewSession(): String {
        currentSessionId = UUID.randomUUID().toString()
        return currentSessionId
    }

    fun getActiveSessionId(): String = currentSessionId

    /**
     * Records actual playback start (debounced so rapid double-taps don't duplicate events).
     * Never called by search typing or search results rendering.
     */
    suspend fun recordPlaybackStart(
        musicDao: MusicDao,
        song: Song,
        source: String = "DIRECT"
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (lastPlayedSongId == song.id && (now - lastPlaybackStartAtMs) < DEDUP_WINDOW_MS) {
            return@withContext
        }

        val previousSongId = lastPlayedSongId
        lastPlayedSongId = song.id
        lastPlaybackStartAtMs = now

        val artistId = AudioSimilarityService.tokenizeArtists(song.artist).firstOrNull() ?: song.artist.lowercase().trim()
        musicDao.insertInteraction(
            UserInteractionEntity(
                userId = "local_user",
                songId = song.id,
                artist = artistId,
                eventType = InteractionEventType.PLAY.name,
                weight = UserTasteProfileService.feedbackWeights.playWeight.toFloat(),
                durationListenedMs = 0L,
                completionPercent = 0f,
                source = source,
                sessionId = currentSessionId,
                timestamp = now
            )
        )

        // Check if this song was recently searched -> record search-to-play conversion boost
        val recentInteractions = musicDao.getRecentInteractions(limit = 30)
        if (source == "SEARCH" || recentInteractions.any { it.songId == song.id && it.eventType == InteractionEventType.SEARCH_SONG.name }) {
            musicDao.insertInteraction(
                UserInteractionEntity(
                    userId = "local_user",
                    songId = song.id,
                    artist = artistId,
                    eventType = InteractionEventType.ALBUM_PLAY.name, // Positive conversion intent
                    weight = 1.2f,
                    source = "SEARCH_CONVERSION",
                    sessionId = currentSessionId,
                    timestamp = now
                )
            )
        }

        // Update sequential transition placeholder (refined when track ends)
        if (previousSongId != null && previousSongId != song.id) {
            upsertTransitionStats(musicDao, previousSongId, song.id, completionPercent = 0.5f, isSkipped = false)
        }

        UserTasteProfileService.invalidateCache()
    }

    /**
     * Records a completed or skipped track end event with deduplication and accurate metrics.
     * Enforces minimum listening threshold before creating a playback_history row.
     */
    suspend fun recordTrackOutcome(
        musicDao: MusicDao,
        song: Song,
        previousSongId: String? = null,
        durationListenedMs: Long,
        completionPercent: Float,
        isSkipped: Boolean,
        source: String = "DIRECT"
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        // Prevent duplicate recording from repeated player state updates for same playback session
        if (lastRecordedEndSongId == song.id && (now - lastRecordedEndAtMs) < DEDUP_WINDOW_MS) {
            return@withContext
        }

        val isMeaningfulPlay = durationListenedMs >= MIN_MEANINGFUL_PLAY_MS || completionPercent >= 0.15f
        val isMeaningfulSkip = isSkipped && durationListenedMs >= MIN_SKIP_DETECTION_MS

        if (!isMeaningfulPlay && !isMeaningfulSkip) {
            return@withContext
        }

        lastRecordedEndSongId = song.id
        lastRecordedEndAtMs = now

        val startTs = (now - durationListenedMs).coerceAtLeast(0L)
        val artistId = AudioSimilarityService.tokenizeArtists(song.artist).firstOrNull() ?: song.artist.lowercase().trim()

        // Record play count only on meaningful listens (not instant <5s skips)
        if (isMeaningfulPlay && !isSkipped) {
            musicDao.incrementPlayCount(song.id)
        }

        musicDao.insertHistory(
            PlaybackHistoryEntity(
                songId = song.id,
                playedAt = now,
                durationListenedMs = durationListenedMs,
                completionPercent = completionPercent.coerceIn(0f, 1f),
                isSkipped = isSkipped,
                source = source,
                userId = "local_user",
                artistId = artistId,
                startTimestamp = startTs,
                endTimestamp = now,
                sessionId = currentSessionId
            )
        )

        val eventType = when {
            isSkipped -> InteractionEventType.SKIP
            completionPercent >= 0.85f -> InteractionEventType.COMPLETE
            else -> InteractionEventType.PLAY
        }

        musicDao.insertInteraction(
            UserInteractionEntity(
                userId = "local_user",
                songId = song.id,
                artist = artistId,
                eventType = eventType.name,
                weight = UserTasteProfileService.feedbackWeights.weightFor(eventType).toFloat(),
                durationListenedMs = durationListenedMs,
                completionPercent = completionPercent,
                source = source,
                sessionId = currentSessionId,
                timestamp = now
            )
        )

        if (previousSongId != null && previousSongId != song.id) {
            upsertTransitionStats(musicDao, previousSongId, song.id, completionPercent, isSkipped)
        }

        // Update recommendation feedback telemetry if track originated from recommendations
        if (source.startsWith("RECOMMEND") || source == "AUTOPLAY" || source == "RADIO") {
            val action = if (isSkipped) "SKIPPED" else if (completionPercent >= 0.85f) "COMPLETED" else "CLICKED"
            RecommendationFeedbackService.logFeedback(
                musicDao = musicDao,
                seedSongId = previousSongId.orEmpty(),
                recommendedSongId = song.id,
                action = action
            )
        }

        UserTasteProfileService.invalidateCache()
    }

    suspend fun recordInteractionEvent(
        musicDao: MusicDao,
        song: Song?,
        artistName: String = "",
        eventType: InteractionEventType,
        source: String = "UI"
    ) = withContext(Dispatchers.IO) {
        val songId = song?.id ?: return@withContext
        val artist = artistName.ifBlank {
            AudioSimilarityService.tokenizeArtists(song.artist).firstOrNull() ?: song.artist.lowercase().trim()
        }
        musicDao.insertInteraction(
            UserInteractionEntity(
                userId = "local_user",
                songId = songId,
                artist = artist,
                eventType = eventType.name,
                weight = UserTasteProfileService.feedbackWeights.weightFor(eventType).toFloat(),
                source = source,
                sessionId = currentSessionId,
                timestamp = System.currentTimeMillis()
            )
        )
        UserTasteProfileService.invalidateCache()
    }

    private suspend fun upsertTransitionStats(
        musicDao: MusicDao,
        fromSongId: String,
        toSongId: String,
        completionPercent: Float,
        isSkipped: Boolean
    ) {
        val existing = musicDao.getTransition(fromSongId, toSongId)
        val updated = if (existing == null) {
            SongTransitionEntity(
                fromSongId = fromSongId,
                toSongId = toSongId,
                transitionCount = 1,
                completionSum = completionPercent.coerceIn(0f, 1f),
                skipCount = if (isSkipped) 1 else 0,
                lastTransitionAt = System.currentTimeMillis()
            )
        } else {
            existing.copy(
                transitionCount = existing.transitionCount + 1,
                completionSum = existing.completionSum + completionPercent.coerceIn(0f, 1f),
                skipCount = existing.skipCount + if (isSkipped) 1 else 0,
                lastTransitionAt = System.currentTimeMillis()
            )
        }
        musicDao.upsertTransition(updated)
    }
}
