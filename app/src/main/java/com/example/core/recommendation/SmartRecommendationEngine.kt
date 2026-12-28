package com.example.core.recommendation

import com.example.core.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * SWARIX Hybrid AI Music Recommendation Engine Coordinator.
 *
 * Unifies:
 * - Content-Based & Audio Feature Cosine Similarity (AudioSimilarityService)
 * - Implicit Matrix Factorization & Item Co-Occurrence Collaborative Filtering (CollaborativeFilteringService)
 * - Markov Sequential Transitions & Session Trajectory (SequentialRecommendationService)
 * - Language-Aware Regional Understanding (LanguageRecommendationService)
 * - 13-Mood & Time-of-Day Context (MoodRecommendationService)
 * - Persistent 10/20/50 Anti-Repetition & Artist/Album Cooldowns (AntiRepetitionService)
 * - 70/20/10 Controlled Exploration & MMR Diversity Optimization (DiversityOptimizationService)
 */
object SmartRecommendationEngine {

    var configWeights = RecommendationWeights()

    val CLUSTERS = listOf(
        SonicCluster(
            name = "BOLLYWOOD_ROMANTIC",
            language = "Hindi",
            artists = setOf(
                "arijit singh", "pritam", "atif aslam", "shreya ghoshal", "kk", "mohit chauhan",
                "jubin nautiyal", "sachin-jigar", "mithoon", "vishal-shekhar", "jasleen royal",
                "armaan malik", "darshan raval", "asees kaur", "tulsi kumar", "palak muchhal",
                "ankit tiwari", "rahat fateh ali khan", "sonu nigam", "javed ali",
                "shankar-ehsaan-loy", "amit trivedi", "neha kakkar", "shilpa rao",
                "monali thakur", "sunidhi chauhan", "sachet-parampara", "rochak kohli", "tanishk bagchi",
                "vishal mishra", "faheem abdullah", "kumar sanu", "udit narayan", "alka yagnik"
            ),
            genres = setOf(
                "bollywood romantic", "romantic acoustic", "love", "soulful",
                "bollywood melodies", "bollywood pop", "romantic", "bollywood", "love classics", "romantic duets"
            ),
            moods = setOf("Love", "Romantic", "Chill", "Emotional", "Relaxing"),
            clashClusterNames = setOf("PUNJABI_HIPHOP_PARTY", "GLOBAL_POP_HOLLYWOOD", "HARYANVI_FOLK_BEATS", "HARD_EDM")
        ),
        SonicCluster(
            name = "BOLLYWOOD_SAD_HEARTBREAK",
            language = "Hindi",
            artists = setOf(
                "arijit singh", "atif aslam", "kk", "b praak", "mustafa zahid",
                "rahat fateh ali khan", "jagjit singh", "sonu nigam", "mohit chauhan",
                "papon", "ankit tiwari", "rochak kohli", "ali zafar", "lucky ali", "vishal mishra", "ami mishra"
            ),
            genres = setOf("sad romantic", "heartbreak", "emotional", "sufi", "sad", "bollywood sad"),
            moods = setOf("Sad", "Heartbreak", "Melancholy", "Emotional", "Calm"),
            clashClusterNames = setOf("PUNJABI_HIPHOP_PARTY", "HARD_EDM", "GLOBAL_POP_HOLLYWOOD", "HARYANVI_FOLK_BEATS")
        ),
        SonicCluster(
            name = "PUNJABI_ROMANTIC_ACOUSTIC",
            language = "Punjabi",
            artists = setOf(
                "b praak", "ammy virk", "gurnam bhullar", "diljit dosanjh", "jassie gill",
                "harrdy sandhu", "jaani", "maninder buttar", "akhil", "sunanda sharma", "prabh gill"
            ),
            genres = setOf("punjabi romantic", "punjabi acoustic", "punjabi sad", "punjabi love"),
            moods = setOf("Love", "Romantic", "Sad", "Emotional", "Chill"),
            clashClusterNames = setOf("GLOBAL_POP_HOLLYWOOD", "HARD_EDM")
        ),
        SonicCluster(
            name = "PUNJABI_HIPHOP_PARTY",
            language = "Punjabi",
            artists = setOf(
                "sidhu moose wala", "diljit dosanjh", "karan aujla", "ap dhillon", "shubh",
                "badshah", "yo yo honey singh", "imran khan", "guru randhawa", "jassie gill",
                "ammy virk", "harrdy sandhu", "garry sandhu", "mankirt aulakh",
                "ikky", "byg byrd", "the prophec", "sukhe", "mickey singh", "bohemia",
                "gurinder gill", "wazir patar", "cheema y", "bally sagoo", "mxrci"
            ),
            genres = setOf(
                "punjabi pop", "punjabi hip-hop", "bhangra", "desi hip-hop",
                "party", "gangsta rap", "punjabi party", "punjabi", "feel-good", "celebration"
            ),
            moods = setOf("Happy", "Party", "Workout", "High Energy", "Energetic", "Motivational"),
            clashClusterNames = setOf("BOLLYWOOD_SAD_HEARTBREAK", "LOFI_FOCUS_AMBIENT", "CLASSICAL_INSTRUMENTAL")
        ),
        SonicCluster(
            name = "HARYANVI_FOLK_BEATS",
            language = "Haryanvi",
            artists = setOf(
                "masoom sharma", "dhanda nyoliwala", "bintu pabra", "gulzaar chhaniwala",
                "renuka panwar", "raju punjabi", "ajay hooda", "ruchika jangid",
                "kd desi", "amit saini rohtakiya", "sumit goswami", "vicky gangwa", "dev chouhan"
            ),
            genres = setOf("haryanvi", "ragni", "desi pop", "dance & party"),
            moods = setOf("Happy", "Party", "Energetic", "Workout"),
            clashClusterNames = setOf("BOLLYWOOD_ROMANTIC", "BOLLYWOOD_SAD_HEARTBREAK", "GLOBAL_POP_HOLLYWOOD", "LOFI_FOCUS_AMBIENT")
        ),
        SonicCluster(
            name = "GLOBAL_POP_HOLLYWOOD",
            language = "English",
            artists = setOf(
                "the weeknd", "taylor swift", "ed sheeran", "bruno mars", "post malone",
                "dua lipa", "justin bieber", "drake", "billie eilish", "ariana grande",
                "coldplay", "imagine dragons", "charlie puth", "shawn mendes", "maroon 5",
                "adele", "sam smith", "harry styles", "selena gomez", "camila cabello",
                "travis scott", "kendrick lamar", "chainsmokers", "marshmello", "david guetta", "daft punk"
            ),
            genres = setOf("pop", "r&b", "synthwave", "dance pop", "alternative pop", "hip-hop", "hollywood", "rock"),
            moods = setOf("Happy", "Chill", "Night Drive", "Focus", "Energetic", "Party"),
            clashClusterNames = setOf("BOLLYWOOD_ROMANTIC", "HARYANVI_FOLK_BEATS", "BHOJPURI_FOLK")
        ),
        SonicCluster(
            name = "LOFI_FOCUS_AMBIENT",
            language = "Instrumental",
            artists = setOf(
                "lofi fruits music", "chilledcow", "kavv", "ludovico einaudi",
                "yiruma", "hans zimmer", "max richter", "ambient collective",
                "pt. hariprasad chaurasia", "swarix lo-fi studio", "ambient music works"
            ),
            genres = setOf("lo-fi", "ambient", "instrumental", "classical piano", "study focus", "focus", "deep focus", "classical instrumental"),
            moods = setOf("Focus", "Study", "Calm", "Meditation", "Relaxing"),
            clashClusterNames = setOf("PUNJABI_HIPHOP_PARTY", "HARD_EDM", "HARYANVI_FOLK_BEATS")
        ),
        SonicCluster(
            name = "INDIAN_INDIE_POP",
            language = "Hindi",
            artists = setOf(
                "anuv jain", "prateek kuhad", "when chai met toast", "the local train",
                "ritviz", "mitraz", "aditya rikhari", "zaeden", "bayaan", "arjun kanungo",
                "raghav chaitanya", "oaff", "savera", "kushagra", "sanam", "king"
            ),
            genres = setOf("indie pop", "hindi indie", "singer-songwriter", "acoustic indie", "chill indie"),
            moods = setOf("Chill", "Romantic", "Relaxing", "Emotional", "Calm"),
            clashClusterNames = setOf("HARYANVI_FOLK_BEATS", "BHOJPURI_FOLK", "HARD_EDM")
        ),
        SonicCluster(
            name = "SOUTH_INDIAN_FILMI",
            language = "Tamil",
            artists = setOf(
                "anirudh ravichander", "sid sriram", "a.r. rahman", "a. r. rahman", "dhee",
                "yuvan shankar raja", "haricharan", "shweta mohan", "sushin shyam", "k. s. harisankar",
                "k. s. chithra", "vineeth sreenivasan", "vijay prakash", "sanjith hegde", "anurag kulkarni",
                "thaman s", "devi sri prasad"
            ),
            genres = setOf("tamil", "telugu", "malayalam", "kannada", "kollywood", "tollywood", "mollywood", "sandalwood"),
            moods = setOf("Romantic", "Energetic", "Party", "Emotional", "Chill", "Motivational"),
            clashClusterNames = setOf("HARYANVI_FOLK_BEATS", "BHOJPURI_FOLK")
        ),
        SonicCluster(
            name = "DESI_RAP_HIPHOP",
            language = "Hindi",
            artists = setOf(
                "divine", "emiway bantai", "mc stan", "kr\$na", "seedhe maut",
                "fotty seven", "dino james", "brodha v", "karma", "paradox",
                "hanumankind", "gd 47", "raftaar", "ikky", "badshah"
            ),
            genres = setOf("indian hip-hop", "desi hip-hop", "hindi rap", "indie rap"),
            moods = setOf("Workout", "Energetic", "Motivational", "Party"),
            clashClusterNames = setOf("BOLLYWOOD_SAD_HEARTBREAK", "LOFI_FOCUS_AMBIENT", "BHOJPURI_FOLK")
        ),
        SonicCluster(
            name = "BHOJPURI_FOLK",
            language = "Bhojpuri",
            artists = setOf("pawan singh", "khesari lal yadav", "ritesh pandey", "shilpi raj"),
            genres = setOf("bhojpuri"),
            moods = setOf("Happy", "Party", "Energetic"),
            clashClusterNames = setOf("GLOBAL_POP_HOLLYWOOD", "LOFI_FOCUS_AMBIENT")
        )
    )

    fun inferLanguage(song: Song): String = LanguageRecommendationService.inferLanguage(song)

    fun findMatchingCluster(song: Song): SonicCluster? {
        val lowerArtist = song.artist.lowercase()
        val lowerGenre = song.genre.lowercase()
        val lowerMood = song.mood.lowercase()

        CLUSTERS.firstOrNull { cluster ->
            cluster.artists.any { lowerArtist.contains(it) || (lowerArtist.length >= 4 && it.contains(lowerArtist)) }
        }?.let { return it }

        CLUSTERS.firstOrNull { cluster ->
            cluster.genres.any { lowerGenre.contains(it) || (lowerGenre.length >= 3 && it.contains(lowerGenre)) }
        }?.let { return it }

        val lang = inferLanguage(song)
        return CLUSTERS.firstOrNull { cluster ->
            (lang == "Unknown" || cluster.language.equals(lang, ignoreCase = true)) &&
                cluster.moods.any { lowerMood.contains(it.lowercase()) }
        }
    }

    /**
     * Backward-compatible scoring helper powered by the upgraded RecommendationRankingService.
     */
    fun scoreSongMatch(
        candidate: Song,
        baseSong: Song,
        filter: RecommendationFilter = RecommendationFilter.ALL,
        userProfile: UserTasteProfile? = null,
        sessionHistory: List<Song> = emptyList(),
        personalizationEnabled: Boolean = true
    ): Double {
        val context = RecommendationContext(
            currentSong = baseSong,
            sessionHistory = sessionHistory,
            recentHistory50Ids = sessionHistory.map { it.id }.reversed(),
            recentArtistNames = sessionHistory.takeLast(2).reversed().map { it.artist },
            recentAlbumNames = sessionHistory.takeLast(3).reversed().map { it.album },
            userProfile = userProfile,
            filter = filter,
            personalizationEnabled = personalizationEnabled,
            timeSlot = MoodRecommendationService.currentTimeSlot(),
            weights = configWeights
        )
        return RecommendationRankingService.scoreCandidate(candidate, baseSong, context).score
    }

    /**
     * Full-context, diversity-optimized, anti-repetition-aware recommendation pipeline.
     */
    fun recommendForContext(
        pool: List<Song>,
        context: RecommendationContext,
        limit: Int = 10,
        deterministic: Boolean = false
    ): List<Song> {
        if (pool.isEmpty()) return emptyList()

        val baseSong = context.currentSong
        val filterRes = AntiRepetitionService.filterEligibleCandidates(
            candidates = pool,
            currentSongId = baseSong?.id,
            context = context,
            minDesiredCount = limit.coerceAtLeast(3)
        )

        val eligible = filterRes.eligibleSongs
        if (eligible.isEmpty()) return emptyList()

        // Stage 1: Populate Two-Tower embeddings, Sequential trajectory, Co-Listening Bridge, and BaRT priors when omitted
        val twoTowerMap = context.twoTowerScores.ifEmpty {
            SpotifyTwoTowerModel.scoreCandidatesByTwoTower(
                candidates = eligible,
                currentSong = baseSong,
                sessionHistory = context.sessionHistory,
                userProfile = context.userProfile,
                personalizationEnabled = context.personalizationEnabled
            )
        }
        val collabMap = context.collaborativeScores.ifEmpty {
            CollaborativeFilteringService.computeCoListeningBridgeScores(eligible, baseSong)
        }
        val seqMap = context.sequentialScores.ifEmpty {
            SequentialRecommendationService.computeSequentialScores(
                currentSong = baseSong,
                pool = eligible,
                transitions = emptyList(),
                sessionHistory = context.sessionHistory
            )
        }
        val bartSnapshot = context.bartBanditSnapshot ?: SpotifyBaRTBanditService.buildSnapshot(
            songMap = (eligible + listOfNotNull(baseSong)).associateBy { it.id }
        )

        val effectiveDeterministic = deterministic || context.deterministic
        val enrichedContext = context.copy(
            twoTowerScores = twoTowerMap,
            collaborativeScores = collabMap,
            sequentialScores = seqMap,
            bartBanditSnapshot = bartSnapshot,
            deterministic = effectiveDeterministic
        )

        val scored = eligible.map { candidate ->
            RecommendationRankingService.scoreCandidate(candidate, baseSong, enrichedContext)
        }

        val diverse = DiversityOptimizationService.selectDiverseBatch(
            scoredCandidates = scored,
            context = enrichedContext,
            limit = limit,
            randomSeed = if (effectiveDeterministic) 42L else null
        ).map { it.song }

        if (diverse.isNotEmpty()) return diverse

        // Graceful fallback if strict scoring excluded everything in a tiny/mismatched pool
        val baseLang = baseSong?.let { inferLanguage(it) }
        val langCompatible = eligible.filter { s ->
            baseLang == null || baseLang == "Unknown" || inferLanguage(s) == baseLang || inferLanguage(s) == "Unknown"
        }
        return (langCompatible.ifEmpty { eligible }).take(limit)
    }

    /**
     * Filters, ranks, and returns diverse, non-repetitive recommendations from a candidate pool.
     */
    fun getRankedRecommendations(
        baseSong: Song,
        pool: List<Song>,
        filter: RecommendationFilter = RecommendationFilter.ALL,
        limit: Int = 10,
        userProfile: UserTasteProfile? = null,
        sessionHistory: List<Song> = emptyList(),
        upcomingQueueIds: Set<String> = emptySet(),
        personalizationEnabled: Boolean = true,
        deterministic: Boolean = false
    ): List<Song> {
        val context = RecommendationContext(
            currentSong = baseSong,
            sessionHistory = sessionHistory,
            recentHistory50Ids = sessionHistory.map { it.id }.reversed(),
            upcomingQueueIds = upcomingQueueIds,
            recentArtistNames = sessionHistory.takeLast(2).reversed().map { it.artist },
            recentAlbumNames = sessionHistory.takeLast(3).reversed().map { it.album },
            userProfile = userProfile,
            filter = filter,
            personalizationEnabled = personalizationEnabled,
            timeSlot = MoodRecommendationService.currentTimeSlot(),
            weights = configWeights
        )
        return recommendForContext(pool, context, limit, deterministic)
    }

    /**
     * Personalized Home / Search recommendations without requiring a single fixed anchor track.
     */
    fun getPersonalizedRecommendations(
        pool: List<Song>,
        userProfile: UserTasteProfile?,
        sessionHistory: List<Song>,
        recentHistory50Ids: List<String> = sessionHistory.map { it.id }.reversed(),
        personalizationEnabled: Boolean = true,
        limit: Int = 12
    ): List<Song> {
        val anchorSong = sessionHistory.lastOrNull()
        val context = RecommendationContext(
            currentSong = anchorSong,
            sessionHistory = sessionHistory,
            recentHistory50Ids = recentHistory50Ids,
            recentArtistNames = sessionHistory.takeLast(2).reversed().map { it.artist },
            recentAlbumNames = sessionHistory.takeLast(3).reversed().map { it.album },
            userProfile = userProfile,
            filter = RecommendationFilter.ALL,
            personalizationEnabled = personalizationEnabled,
            timeSlot = MoodRecommendationService.currentTimeSlot(),
            weights = configWeights
        )
        return recommendForContext(pool, context, limit)
    }

    /**
     * Sequential Next-Track Prediction:
     * Predicts the single most optimal, non-repetitive next song for continuous playback.
     */
    fun predictNextTrack(
        currentSong: Song,
        pool: List<Song>,
        sessionHistory: List<Song> = emptyList(),
        userProfile: UserTasteProfile? = null,
        recentHistory50Ids: List<String> = sessionHistory.map { it.id }.reversed(),
        upcomingQueueIds: Set<String> = emptySet(),
        personalizationEnabled: Boolean = true
    ): Song? {
        val context = RecommendationContext(
            currentSong = currentSong,
            sessionHistory = sessionHistory,
            recentHistory50Ids = recentHistory50Ids,
            upcomingQueueIds = upcomingQueueIds,
            recentArtistNames = (listOf(currentSong.artist) + sessionHistory.takeLast(2).reversed().map { it.artist }).distinct(),
            recentAlbumNames = (listOf(currentSong.album) + sessionHistory.takeLast(3).reversed().map { it.album }).distinct(),
            userProfile = userProfile,
            filter = RecommendationFilter.ALL,
            radioMode = RadioMode.AUTOPLAY,
            personalizationEnabled = personalizationEnabled,
            timeSlot = MoodRecommendationService.currentTimeSlot(),
            weights = configWeights
        )
        return recommendForContext(pool, context, limit = 1).firstOrNull()
    }

    /**
     * Dynamic Cloud Radio: Fetches authentic, paged online radio tracks from JioSaavn
     * tailored to the playing artist, genre, language, and mood without repeating stale results.
     */
    suspend fun fetchOnlineRadio(
        baseSong: Song,
        limit: Int = 20,
        sessionHistory: List<Song> = emptyList(),
        userProfile: UserTasteProfile? = null
    ): List<Song> = withContext(Dispatchers.IO) {
        val fetched = CandidateGenerationService.fetchDiverseOnlineCandidates(
            baseSong = baseSong,
            targetLanguage = inferLanguage(baseSong).takeIf { it != "Unknown" },
            targetMood = baseSong.mood,
            targetGenre = baseSong.genre,
            radioMode = RadioMode.SONG_RADIO,
            limit = limit,
            forceNextPage = true
        )
        if (fetched.isEmpty()) return@withContext emptyList()
        getRankedRecommendations(
            baseSong = baseSong,
            pool = fetched,
            filter = RecommendationFilter.ALL,
            limit = limit,
            userProfile = userProfile,
            sessionHistory = sessionHistory
        )
    }
}
