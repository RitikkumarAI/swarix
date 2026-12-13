# SWARIX Hybrid AI Music Recommendation Engine Architecture

## 1. Root Cause Analysis of Previous Repetition
Prior to v3.1, SWARIX repeatedly played the same 4–5 songs due to three structural defects:
1. `MainActivity` passed the entire `allSongs` (~22 seed songs) into `PlayerManager.playSong(song, allSongs)`, and `PlayerManager.playSong()` deterministically sorted those exact tracks using static integer rules (`calculateAffinityScore`).
2. Because the entire catalog was pushed into ExoPlayer's timeline, `exoPlayer.hasNextMediaItem()` remained `true` across static seed tracks, preventing `onAutoplayNeeded` from triggering and causing `PlayerManager.getSmartNextIndex()` to ping-pong among top-tied tracks.
3. `MainViewModel.onAutoplayNeeded` bypassed `UserTasteProfile` and `sessionHistory`, and aborted online radio discovery whenever `localMatches.size >= 4`, trapping playback in the local seed subset.
4. `PlayerManager.recordTrackEnd` and `MainViewModel.playSong` wrote duplicate `playback_history` rows (up to 3x per track play).

## 2. Modular Hybrid Engine (`com.example.core.recommendation.*`)
- **`RecommendationModels.kt`**: Configurable `RecommendationWeights` (25% Audio/Content, 20% User Taste, 15% Language, 15% Mood, 10% Genre, 10% User Behaviour, 5% Discovery), 13 interaction event types, `CooldownConfig`, `ExplorationConfig`, 13 supported moods, 12+ regional/global languages, and `RecommendationQualityMetrics`.
- **`AudioSimilarityService.kt`**: Multi-dimensional Cosine Similarity across genuine DSP/metadata features (BPM with half-time/double-time compatibility, energy, danceability, acousticness, instrumentalness, valence, loudness) plus metadata fallback without inventing synthetic audio metrics.
- **`LanguageRecommendationService.kt`**: Script detection (Devanagari, Gurmukhi, Tamil, Telugu, Malayalam, Kannada, Bengali, Gujarati), explicit API/DB language tags, and regional artist registry.
- **`MoodRecommendationService.kt`**: Classification across 13 moods (`Happy`, `Sad`, `Romantic`, `Emotional`, `Energetic`, `Relaxing`, `Calm`, `Motivational`, `Party`, `Devotional`, `Focus`, `Workout`, `Chill`), clash prevention, and time-of-day context weighting.
- **`UserTasteProfileService.kt`**: Recency-decayed, weighted continuous profile across all 13 interaction events with strict cold-start isolation and search-intent separation.
- **`CollaborativeFilteringService.kt`**: Regularized Implicit-Feedback Matrix Factorization (`k = 8` latent factors), item-item playlist co-occurrence, and taste-cohort similarity.
- **`SequentialRecommendationService.kt`**: First/second-order Markov transition scoring (`song_transitions`) + session trajectory cohesion.
- **`AntiRepetitionService.kt`**: Persistent cross-session cooldown windows (Last 10 / Last 20 / Last 50 tracks, recent artists/albums, queue deduplication) with 4-tier graceful relaxation for small catalogs.
- **`CandidateGenerationService.kt`**: Multi-source generation with paged rotating JioSaavn queries and TTL caching.
- **`RecommendationRankingService.kt` & `DiversityOptimizationService.kt`**: Hybrid scoring with negative/positive adjustments, personalization toggle compliance, Maximal Marginal Relevance (MMR), artist caps, and configurable 70% / 20% / 10% exploration sampling.
- **`SmartQueueService.kt` & `AutoplayService.kt`**: Protects manually added queue tracks and playlists while refreshing auto-recommended tails when searching or finishing queues; powers Autoplay, Song, Artist, Genre, Mood, and Playlist Radio with resilient metadata fallback.
- **`ListeningHistoryService.kt` & `RecommendationFeedbackService.kt`**: Debounced playback telemetry, Markov transition updates, and CTR / completion / skip / diversity / language accuracy metrics.

## 3. Room Database Schema (v5, Safe `MIGRATION_4_5`)
- Indexed `songs` (`artist`, `genre`, `mood`, `language`) + nullable audio feature columns (`bpm`, `energy`, `danceability`, `acousticness`, `instrumentalness`, `valence`, `loudnessDb`, `releaseYear`, `subgenre`, `vocalStyle`, `isAvailable`).
- Enriched `playback_history` (`userId`, `artistId`, `startTimestamp`, `endTimestamp`, `sessionId`) with indices.
- Added `user_interactions`, `song_transitions`, `recommendation_feedback`, and `user_disliked_songs`.
