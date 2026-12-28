package com.example.core.recommendation

import com.example.core.model.Song
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Spotify-Style Decoupled Two-Tower Retrieval & Dense Representation Engine.
 *
 * Mirrors Spotify's Stage-1 Candidate Retrieval architecture:
 * - Item (Track) Tower: Encodes each song into a 16-dimensional L2-normalized dense
 *   latent embedding capturing acoustic dynamics, genre/cluster subspace, language,
 *   release era, and popularity priors (using genuine DSP features when present and
 *   calibrated semantic priors otherwise without fabricating fake Song.bpm fields).
 * - User Tower: Dual-horizon fusion of Long-Term User Affinity Vector (trained from
 *   likes, completions, replays, playlists minus skips/dislikes) and Short-Term Session
 *   Trajectory Vector (exponentially decayed over recent session tracks + active seed).
 * - ANN-style Inner Product Scoring: Fast dot-product similarity `u · v` in milliseconds.
 */
object SpotifyTwoTowerModel {

    const val EMBEDDING_DIM = 16

    /**
     * Curated Music-Graph Co-Listening Neighborhoods (analogous to Spotify playlist
     * co-occurrence & music2vec artist-neighborhood embeddings for online expansion).
     */
    val ARTIST_CO_LISTENING_NEIGHBORS: Map<String, List<String>> = mapOf(
        "arijit singh" to listOf("Pritam", "Atif Aslam", "Vishal Mishra", "Mithoon", "Jubin Nautiyal", "Shreya Ghoshal", "Anuv Jain", "Sachin-Jigar"),
        "pritam" to listOf("Arijit Singh", "KK", "Mohit Chauhan", "Shilpa Rao", "Atif Aslam", "Jubin Nautiyal"),
        "atif aslam" to listOf("Arijit Singh", "Rahat Fateh Ali Khan", "Mustafa Zahid", "KK", "Mohit Chauhan", "Pritam"),
        "shreya ghoshal" to listOf("Arijit Singh", "Sonu Nigam", "Armaan Malik", "Palak Muchhal", "Javed Ali", "Amit Trivedi"),
        "vishal mishra" to listOf("Arijit Singh", "Darshan Raval", "Sachet-Parampara", "B Praak", "Jubin Nautiyal"),
        "jubin nautiyal" to listOf("Arijit Singh", "Asees Kaur", "Atif Aslam", "Vishal Mishra", "Armaan Malik"),
        "anuv jain" to listOf("Prateek Kuhad", "Aditya Rikhari", "Mitraz", "When Chai Met Toast", "Zaeden"),
        "prateek kuhad" to listOf("Anuv Jain", "When Chai Met Toast", "The Local Train", "Mitraz", "Ritviz"),
        "sidhu moose wala" to listOf("Karan Aujla", "Diljit Dosanjh", "Shubh", "AP Dhillon", "BYG BYRD"),
        "karan aujla" to listOf("Sidhu Moose Wala", "Diljit Dosanjh", "AP Dhillon", "Shubh", "Ikky", "Gurinder Gill"),
        "diljit dosanjh" to listOf("Karan Aujla", "AP Dhillon", "Guru Randhawa", "Sidhu Moose Wala", "Harrdy Sandhu", "Ammy Virk"),
        "ap dhillon" to listOf("Gurinder Gill", "Shubh", "Karan Aujla", "Diljit Dosanjh", "The PropheC"),
        "shubh" to listOf("AP Dhillon", "Karan Aujla", "Sidhu Moose Wala", "Diljit Dosanjh", "Cheema Y"),
        "masoom sharma" to listOf("Dhanda Nyoliwala", "Gulzaar Chhaniwala", "Renuka Panwar", "Bintu Pabra", "Sumit Goswami"),
        "dhanda nyoliwala" to listOf("Masoom Sharma", "Khasa Aala Chahar", "Sumit Goswami", "Paradox"),
        "divine" to listOf("KR\$NA", "Seedhe Maut", "Raftaar", "Badshah", "Hanumankind"),
        "the weeknd" to listOf("Bruno Mars", "Dua Lipa", "Ariana Grande", "Daft Punk", "Post Malone", "Billie Eilish"),
        "taylor swift" to listOf("Sabrina Carpenter", "Olivia Rodrigo", "Ed Sheeran", "Billie Eilish", "Selena Gomez"),
        "billie eilish" to listOf("Sabrina Carpenter", "SZA", "The Weeknd", "Taylor Swift", "Dua Lipa"),
        "ed sheeran" to listOf("Shawn Mendes", "Taylor Swift", "Charlie Puth", "Coldplay", "Bruno Mars"),
        "bruno mars" to listOf("Lady Gaga", "The Weeknd", "Dua Lipa", "Maroon 5", "Ed Sheeran"),
        "sabrina carpenter" to listOf("Taylor Swift", "Dua Lipa", "Ariana Grande", "Olivia Rodrigo", "Billie Eilish"),
        "bts" to listOf("Jung Kook", "BLACKPINK", "NewJeans", "The Weeknd", "Bruno Mars"),
        "anirudh ravichander" to listOf("A.R. Rahman", "Sid Sriram", "Yuvan Shankar Raja", "Dhee", "Santhosh Narayanan"),
        "a.r. rahman" to listOf("Anirudh Ravichander", "Sid Sriram", "Yuvan Shankar Raja", "Shreya Ghoshal", "Sonu Nigam")
    )

    /**
     * Looks up co-listened peer artists using the Spotify-style Artist Neighborhood Graph.
     */
    fun getCoListeningNeighbors(artistString: String): List<String> {
        val tokens = AudioSimilarityService.tokenizeArtists(artistString)
        val neighbors = LinkedHashSet<String>()
        for (t in tokens) {
            ARTIST_CO_LISTENING_NEIGHBORS[t]?.forEach { peer ->
                if (!tokens.contains(peer.lowercase())) {
                    neighbors.add(peer)
                }
            }
        }
        return neighbors.toList()
    }

    /**
     * Item (Track) Tower: encodes a song into an L2-normalized 16-d representation vector.
     */
    fun encodeItemEmbedding(song: Song): FloatArray {
        val vec = FloatArray(EMBEDDING_DIM)
        val mood = MoodRecommendationService.resolveMood(song)
        val lang = LanguageRecommendationService.inferLanguage(song)
        val cluster = SmartRecommendationEngine.findMatchingCluster(song)
        val text = "${song.genre} ${song.subgenre} ${song.mood} ${song.title}".lowercase()

        // 0: Arousal / Energy
        val energyPrior = when (mood) {
            SwarixMood.PARTY, SwarixMood.WORKOUT, SwarixMood.ENERGETIC -> 0.88f
            SwarixMood.HAPPY, SwarixMood.MOTIVATIONAL -> 0.72f
            SwarixMood.ROMANTIC, SwarixMood.CHILL -> 0.48f
            SwarixMood.SAD, SwarixMood.EMOTIONAL -> 0.34f
            SwarixMood.FOCUS, SwarixMood.CALM, SwarixMood.RELAXING, SwarixMood.DEVOTIONAL -> 0.22f
        }
        vec[0] = (song.energy ?: energyPrior).coerceIn(0f, 1f)

        // 1: Valence / Emotional Positivity
        val valencePrior = when (mood) {
            SwarixMood.HAPPY, SwarixMood.PARTY -> 0.85f
            SwarixMood.MOTIVATIONAL, SwarixMood.ROMANTIC -> 0.68f
            SwarixMood.ENERGETIC, SwarixMood.CHILL -> 0.55f
            SwarixMood.FOCUS, SwarixMood.CALM, SwarixMood.DEVOTIONAL -> 0.48f
            SwarixMood.EMOTIONAL -> 0.30f
            SwarixMood.SAD -> 0.16f
            else -> 0.50f
        }
        vec[1] = (song.valence ?: valencePrior).coerceIn(0f, 1f)

        // 2: Acoustic / Organic Warmth
        val acousticPrior = when {
            text.contains("acoustic") || text.contains("unplugged") || text.contains("flute") || text.contains("sufi") -> 0.85f
            cluster?.name in setOf("INDIAN_INDIE_POP", "BOLLYWOOD_ROMANTIC", "BOLLYWOOD_SAD_HEARTBREAK", "LOFI_FOCUS_AMBIENT") -> 0.68f
            cluster?.name in setOf("PUNJABI_HIPHOP_PARTY", "DESI_RAP_HIPHOP", "GLOBAL_POP_HOLLYWOOD") -> 0.24f
            else -> 0.48f
        }
        vec[2] = (song.acousticness ?: acousticPrior).coerceIn(0f, 1f)

        // 3: Danceability / Groove
        val dancePrior = when {
            mood in setOf(SwarixMood.PARTY, SwarixMood.WORKOUT, SwarixMood.HAPPY) -> 0.84f
            text.contains("bhangra") || text.contains("hip-hop") || text.contains("dance") || text.contains("pop") -> 0.78f
            mood in setOf(SwarixMood.SAD, SwarixMood.CALM, SwarixMood.FOCUS) -> 0.28f
            else -> 0.52f
        }
        vec[3] = (song.danceability ?: dancePrior).coerceIn(0f, 1f)

        // 4: Instrumentalness
        val instPrior = if (lang == "Instrumental" || text.contains("instrumental") || text.contains("flute") || text.contains("piano")) 0.90f else 0.08f
        vec[4] = (song.instrumentalness ?: instPrior).coerceIn(0f, 1f)

        // 5: Release Era Recency
        val year = song.releaseYear ?: 2021
        vec[5] = ((year - 1960f) / 70f).coerceIn(0.05f, 1f)

        // 6: Popularity Log-Prior
        vec[6] = (ln((song.playCount.coerceAtLeast(0) + 1).toDouble()) / 10.0).toFloat().coerceIn(0.05f, 1f)

        // 7: Duration Smooth Normalization
        val durSec = if (song.durationMs > 0L) song.durationMs / 1000f else 210f
        vec[7] = (durSec / 380f).coerceIn(0.15f, 1f)

        // 8..13: Language Manifold One-Hot / Smooth Projection
        when (lang) {
            "Hindi" -> vec[8] = 1.0f
            "Punjabi" -> vec[9] = 1.0f
            "Haryanvi", "Bhojpuri" -> vec[10] = 1.0f
            "English" -> vec[11] = 1.0f
            "Tamil", "Telugu", "Malayalam", "Kannada" -> vec[12] = 1.0f
            "Instrumental" -> vec[13] = 1.0f
            else -> vec[13] = 0.5f
        }

        // 14..15: Macro Sonic Subspaces (Melodic/Soul vs Beat/Rhythm/Ambient)
        when (cluster?.name) {
            "BOLLYWOOD_ROMANTIC", "BOLLYWOOD_SAD_HEARTBREAK", "PUNJABI_ROMANTIC_ACOUSTIC", "INDIAN_INDIE_POP" -> vec[14] = 0.95f
            "PUNJABI_HIPHOP_PARTY", "HARYANVI_FOLK_BEATS", "DESI_RAP_HIPHOP", "BHOJPURI_FOLK" -> vec[15] = 0.95f
            "GLOBAL_POP_HOLLYWOOD" -> {
                vec[14] = 0.40f
                vec[15] = 0.70f
            }
            "LOFI_FOCUS_AMBIENT" -> {
                vec[4] = maxOf(vec[4], 0.75f)
                vec[14] = 0.45f
            }
            "SOUTH_INDIAN_FILMI" -> {
                vec[14] = 0.65f
                vec[15] = 0.55f
            }
        }

        return normalizeL2(vec)
    }

    /**
     * User Tower: builds a 16-d L2-normalized embedding merging:
     * - Long-Term Taste Vector (from UserTasteProfile liked/completed/affinity priors)
     * - Short-Term Session Vector (recency-weighted over currentSong + recent sessionHistory)
     */
    fun encodeUserEmbedding(
        currentSong: Song?,
        sessionHistory: List<Song>,
        userProfile: UserTasteProfile?,
        catalogById: Map<String, Song>,
        personalizationEnabled: Boolean = true
    ): FloatArray {
        val longTerm = FloatArray(EMBEDDING_DIM)
        var longTermWeightSum = 0.0

        if (personalizationEnabled && userProfile != null) {
            // Pull long-term taste signals from liked, replayed, completed, saved tracks (positive)
            val positiveSeedIds = (
                userProfile.likedSongIds +
                    userProfile.replayedSongIds +
                    userProfile.playlistSavedSongIds +
                    userProfile.completedSongIds
                ).distinct().take(40)

            for (id in positiveSeedIds) {
                val track = catalogById[id] ?: continue
                val w = when {
                    userProfile.likedSongIds.contains(id) -> 1.6
                    userProfile.replayedSongIds.contains(id) -> 1.4
                    userProfile.playlistSavedSongIds.contains(id) -> 1.3
                    else -> 1.0
                }
                val emb = encodeItemEmbedding(track)
                for (i in 0 until EMBEDDING_DIM) {
                    longTerm[i] += (emb[i] * w).toFloat()
                }
                longTermWeightSum += w
            }

            // Subtract negative skip/dislike vectors cleanly
            val negativeIds = (userProfile.dislikedSongIds + userProfile.skippedSongIds).distinct().take(20)
            for (id in negativeIds) {
                val track = catalogById[id] ?: continue
                val pen = if (userProfile.dislikedSongIds.contains(id)) 0.9 else 0.45
                val emb = encodeItemEmbedding(track)
                for (i in 0 until EMBEDDING_DIM) {
                    longTerm[i] -= (emb[i] * pen).toFloat()
                }
            }

            // Inject normalized language & mood affinity priors for sparse history stability
            userProfile.languageAffinities.forEach { (lang, aff) ->
                val idx = when (lang) {
                    "Hindi" -> 8
                    "Punjabi" -> 9
                    "Haryanvi", "Bhojpuri" -> 10
                    "English" -> 11
                    "Tamil", "Telugu", "Malayalam", "Kannada" -> 12
                    else -> 13
                }
                longTerm[idx] += (aff * 0.85).toFloat()
                longTermWeightSum += aff * 0.5
            }
        }

        val shortTerm = FloatArray(EMBEDDING_DIM)
        var shortTermWeightSum = 0.0

        val sessionSlice = sessionHistory.takeLast(5)
        for ((idx, track) in sessionSlice.withIndex()) {
            val recencyDecay = exp(-((sessionSlice.lastIndex - idx) * 0.55))
            val emb = encodeItemEmbedding(track)
            for (d in 0 until EMBEDDING_DIM) {
                shortTerm[d] += (emb[d] * recencyDecay).toFloat()
            }
            shortTermWeightSum += recencyDecay
        }

        if (currentSong != null) {
            val curEmb = encodeItemEmbedding(currentSong)
            val anchorWeight = 2.2
            for (d in 0 until EMBEDDING_DIM) {
                shortTerm[d] += (curEmb[d] * anchorWeight).toFloat()
            }
            shortTermWeightSum += anchorWeight
        }

        val hasLT = longTermWeightSum > 0.01
        val hasST = shortTermWeightSum > 0.01

        val combined = FloatArray(EMBEDDING_DIM)
        val normLT = if (hasLT) normalizeL2(longTerm) else longTerm
        val normST = if (hasST) normalizeL2(shortTerm) else shortTerm

        val (ltAlpha, stBeta) = when {
            hasST && hasLT && currentSong != null -> 0.30f to 0.70f // Active seed pivots smoothly immediately
            hasLT -> 1.0f to 0.0f                                   // Home Personalized feed
            hasST -> 0.0f to 1.0f                                   // Cold start / active seed only
            else -> return FloatArray(EMBEDDING_DIM)
        }

        for (i in 0 until EMBEDDING_DIM) {
            combined[i] = maxOf(0f, normLT[i] * ltAlpha + normST[i] * stBeta)
        }
        return normalizeL2(combined)
    }

    /**
     * Stage-1 Fast Two-Tower Retrieval: scores candidates by dense cosine inner product `u · v`.
     */
    fun scoreCandidatesByTwoTower(
        candidates: List<Song>,
        currentSong: Song?,
        sessionHistory: List<Song>,
        userProfile: UserTasteProfile?,
        personalizationEnabled: Boolean = true
    ): Map<String, Double> {
        if (candidates.isEmpty()) return emptyMap()
        val catalogMap = HashMap<String, Song>(candidates.size + sessionHistory.size + 1)
        candidates.forEach { catalogMap[it.id] = it }
        sessionHistory.forEach { catalogMap[it.id] = it }
        if (currentSong != null) catalogMap[currentSong.id] = currentSong

        val userVec = encodeUserEmbedding(
            currentSong = currentSong,
            sessionHistory = sessionHistory,
            userProfile = userProfile,
            catalogById = catalogMap,
            personalizationEnabled = personalizationEnabled
        )
        val hasUserSignal = userVec.any { it > 0.0001f }
        if (!hasUserSignal) return emptyMap()

        val result = HashMap<String, Double>(candidates.size)
        for (song in candidates) {
            val itemVec = encodeItemEmbedding(song)
            result[song.id] = cosineDot(userVec, itemVec)
        }
        return result
    }

    /**
     * Top-K ANN-style Retrieval returning both the subset of highest-affinity tracks and their scores.
     */
    fun retrieveTopKCandidates(
        pool: List<Song>,
        currentSong: Song?,
        sessionHistory: List<Song>,
        userProfile: UserTasteProfile?,
        topK: Int = 80,
        personalizationEnabled: Boolean = true
    ): Pair<List<Song>, Map<String, Double>> {
        val scores = scoreCandidatesByTwoTower(pool, currentSong, sessionHistory, userProfile, personalizationEnabled)
        if (scores.isEmpty()) return pool.take(topK) to emptyMap()
        val top = pool
            .sortedByDescending { scores[it.id] ?: 0.0 }
            .take(topK)
        return top to scores
    }

    fun cosineDot(a: FloatArray, b: FloatArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
        }
        return dot.coerceIn(0.0, 1.0)
    }

    private fun normalizeL2(v: FloatArray): FloatArray {
        var normSq = 0.0
        for (x in v) normSq += x * x
        val norm = sqrt(normSq)
        if (norm < 1e-8) return v
        val out = FloatArray(v.size)
        for (i in v.indices) {
            out[i] = (v[i] / norm).toFloat()
        }
        return out
    }
}
