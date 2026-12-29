package com.example.core.ai

import com.example.core.catalog.ArtistCatalogRegistry
import com.example.core.equalizer.EqualizerPresets
import com.example.core.model.Song
import com.example.core.recommendation.AudioSimilarityService
import com.example.core.recommendation.LanguageRecommendationService
import com.example.core.recommendation.MoodRecommendationService
import com.example.core.recommendation.RadioMode
import com.example.core.recommendation.RecommendationContext
import com.example.core.recommendation.RecommendationFilter
import com.example.core.recommendation.SmartRecommendationEngine
import com.example.core.recommendation.SpotifyBaRTBanditService
import com.example.core.recommendation.SpotifyTwoTowerModel
import com.example.core.recommendation.SwarixMood
import com.example.core.recommendation.UserTasteProfile
import com.example.core.search.SwarixElasticVectorSearchEngine

enum class AiBlendMode(val label: String, val badge: String) {
    AUTO("Auto", "✨"),
    RECOMMENDED("Recommended", "🎯"),
    SIMILAR("Similar", "🎵"),
    FAMILIAR("Familiar", "❤️"),
    MIX_BLEND("50/50 Blend", "🔀")
}

enum class AiDjMode(val displayName: String) {
    OFF("Off"),
    LOW("Low Commentary"),
    FULL("AI DJ Host")
}

enum class RefinementKind {
    NONE,
    ADD_MORE,
    SLOWER_SOFTER,
    FASTER_ENERGETIC,
    REMOVE_PARTY,
    MORE_FAMILIAR,
    MORE_FRESH
}

enum class CopilotCommand {
    CURATE_PLAYLIST,
    REFINE_PLAYLIST,
    PLAY_SONG_AND_SIMILAR,
    QUEUE_SIMILAR_NEXT,
    APPLY_EQUALIZER,
    SET_SLEEP_TIMER,
    SAVE_CURRENT_PLAYLIST,
    SKIP_AND_SIMILAR,
    AI_DJ_START,
    LORE_QA
}

data class AiCuratedTrack(
    val song: Song,
    val reasonBadge: String,
    val modeTag: AiBlendMode,
    val matchPercent: Int,
    val isOnlineDiscovery: Boolean = false
)

sealed interface AiCopilotAction {
    data class PlaySongs(val songs: List<Song>) : AiCopilotAction
    data class PlayNextInQueue(val songs: List<Song>) : AiCopilotAction
    data class AddToQueue(val songs: List<Song>) : AiCopilotAction
    data class ApplyEqualizer(val presetName: String) : AiCopilotAction
    data class SetSleepTimer(val minutes: Int) : AiCopilotAction
    data class SavePlaylist(val title: String, val songs: List<Song>) : AiCopilotAction
    data class SkipNextAndQueueSimilar(val queueSongs: List<Song>) : AiCopilotAction
    data class SetAiDjMode(val mode: AiDjMode, val startTracks: List<Song> = emptyList()) : AiCopilotAction
}

data class AiPromptIntent(
    val rawPrompt: String,
    val cleanedSubject: String,
    val blendMode: AiBlendMode,
    val targetLanguage: String? = null,
    val targetMood: String? = null,
    val targetArtist: String? = null,
    val requestedCount: Int = 8,
    val eqPresetTarget: String? = null,
    val sleepTimerMinutes: Int? = null,
    val refinementKind: RefinementKind = RefinementKind.NONE,
    val copilotCommand: CopilotCommand = CopilotCommand.CURATE_PLAYLIST
)

data class AiTurnResponse(
    val replyText: String,
    val playlistTitle: String,
    val curatedTracks: List<AiCuratedTrack> = emptyList(),
    val actionLabel: String? = null,
    val copilotAction: AiCopilotAction? = null,
    val detectedBlendMode: AiBlendMode = AiBlendMode.AUTO,
    val isLoreAnswer: Boolean = false
)

/**
 * Unified Conversational AI Copilot & Playlist Curation Brain for Swarix.
 *
 * Understands natural English, Hindi, and Hinglish prompts for:
 * - Personalized Recommended, Similar, Familiar, and 50/50 Mix Blend playlist generation
 * - Multi-turn follow-up refinements ("5 aur haryanvi gaane add karo", "slow songs", "remove party")
 * - Direct player Copilot control ("queue similar next", "15 min sleep timer", "bass boost EQ", "save playlist")
 * - Live online song, artist & lyric discovery via injected JioSaavn/LRCLIB fetchers
 * - Artist & Song Q&A grounded in metadata, co-listening graph & optional Gemini insight
 */
object SwarixAiOrchestrator {

    private val COUNT_REGEX = Regex("\\b(\\d{1,2})\\s+(?:more\\s+)?(?:songs|song|tracks|track|gaane|gane|गाने)\\b", RegexOption.IGNORE_CASE)
    private val TIMER_MIN_REGEX = Regex("\\b(\\d{1,3})\\s*(?:min|mins|minute|minutes|m|मिनट)\\b", RegexOption.IGNORE_CASE)

    private val NOISE_TOKENS = setOf(
        "play", "make", "create", "build", "give", "suggest", "recommend", "curate", "playlist", "mix",
        "for", "me", "my", "please", "some", "songs", "song", "tracks", "track", "music", "karo",
        "banao", "bana", "do", "dena", "chala", "chalao", "bajao", "sunao", "lagao", "gaane", "gane",
        "gaana", "ke", "ka", "ki", "se", "aur", "mein", "me", "ko", "like", "jaise", "jaisa",
        "similar", "familiar", "vibe", "with", "about", "this", "the", "a", "an", "add", "queue",
        "बनाओ", "गाने", "चलाओ", "बजाओ", "सुनाओ", "लगाओ", "प्लेलिस्ट", "के", "की", "का", "मेरे", "लिए"
    )

    fun parsePromptIntent(
        rawPrompt: String,
        explicitBlendMode: AiBlendMode = AiBlendMode.AUTO,
        hasPreviousPlaylist: Boolean = false
    ): AiPromptIntent {
        val trimmed = rawPrompt.trim()
        val lower = trimmed.lowercase()

        val blendMode = when {
            explicitBlendMode != AiBlendMode.AUTO -> explicitBlendMode
            lower.contains("50/50") || lower.contains("blend") || lower.contains("ब्लेंड") ||
                (lower.contains("familiar") && (lower.contains("new") || lower.contains("similar") || lower.contains("naye"))) ->
                AiBlendMode.MIX_BLEND
            lower.contains("familiar") || lower.contains("pasand") || lower.contains("purane") ||
                lower.contains("comfort") || lower.contains("throwback") || lower.contains("my fav") ||
                lower.contains("फैमिलियर") || lower.contains("पुराने") || lower.contains("पसंदीदा") ->
                AiBlendMode.FAMILIAR
            lower.contains("similar") || lower.contains("jaisa") || lower.contains("jaise") ||
                lower.contains("milta julta") || lower.contains("related") || lower.contains("like this") ||
                lower.contains("सिमिलर") || lower.contains("जैसा") || lower.contains("जैसे") ->
                AiBlendMode.SIMILAR
            lower.contains("recommend") || lower.contains("suggest") || lower.contains("for me") ||
                lower.contains("रिकमेंड") || lower.contains("सुझाव") ->
                AiBlendMode.RECOMMENDED
            else -> AiBlendMode.AUTO
        }

        val targetLanguage = detectLanguage(lower)
        val targetMood = detectMood(lower)
        val targetArtist = resolveArtistFromPrompt(trimmed)

        val countMatch = COUNT_REGEX.find(lower)
        val requestedCount = countMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(4, 20) ?: 8

        // Detect EQ command
        val eqTarget = detectEqualizerTarget(lower)

        // Detect Sleep Timer
        val timerMatch = TIMER_MIN_REGEX.find(lower)
        val sleepMins = if (timerMatch != null && (lower.contains("timer") || lower.contains("sleep") || lower.contains("band") || lower.contains("टाइमर") || lower.contains("बंद"))) {
            timerMatch.groupValues[1].toIntOrNull()?.coerceIn(1, 240)
        } else null

        // Detect Follow-up Refinement
        val refinement = if (hasPreviousPlaylist) {
            when {
                lower.contains("remove party") || lower.contains("party hata") || lower.contains("पार्टी हटा") ->
                    RefinementKind.REMOVE_PARTY
                lower.contains("slower") || lower.contains("slow") || lower.contains("soft") ||
                    lower.contains("chill kar") || lower.contains("धीमा") ->
                    RefinementKind.SLOWER_SOFTER
                lower.contains("faster") || lower.contains("fast") || lower.contains("energy") ||
                    lower.contains("tez") || lower.contains("तेज़") ->
                    RefinementKind.FASTER_ENERGETIC
                lower.contains("more familiar") || lower.contains("aur purane") ->
                    RefinementKind.MORE_FAMILIAR
                lower.contains("fresh") || lower.contains("naye") || lower.contains("discover") ->
                    RefinementKind.MORE_FRESH
                lower.contains("aur") || lower.contains("add more") || lower.contains("more song") ||
                    lower.contains("jodo") || lower.contains("और गाने") || lower.contains("जोड़ो") ->
                    RefinementKind.ADD_MORE
                else -> RefinementKind.NONE
            }
        } else {
            RefinementKind.NONE
        }

        val isExplicitPlaySong = (lower.startsWith("play ") || lower.startsWith("bajao ") || lower.startsWith("chala") ||
            lower.contains("chalao") || lower.contains("bajao") || lower.contains("sunao") || lower.contains("लगाओ") ||
            lower.contains("बजाओ") || lower.contains("चलाओ")) &&
            !lower.contains("playlist") && !lower.contains("mix") && !lower.contains("प्लेलिस्ट")

        val isLoreQuestion = (lower.contains("who sang") || lower.contains("which movie") || lower.contains("which album") ||
            lower.contains("kis movie") || lower.contains("kiska gaana") || lower.contains("kisne gaya") ||
            lower.contains("tell me about") || lower.contains("about this song") || lower.contains("about this artist") ||
            lower.contains("explain") || lower.contains("किस मूवी") || lower.contains("किसने गाया") ||
            lower.contains("बारे में बताओ")) && !lower.contains("playlist") && !lower.contains("प्लेलिस्ट")

        val copilotCommand = when {
            sleepMins != null -> CopilotCommand.SET_SLEEP_TIMER
            eqTarget != null -> CopilotCommand.APPLY_EQUALIZER
            lower.contains("save playlist") || lower.contains("save this playlist") || lower.contains("प्लेलिस्ट सेव") ->
                CopilotCommand.SAVE_CURRENT_PLAYLIST
            lower.contains("ai dj") || lower.contains("dj mode") || lower.contains("dj host") || lower.contains("डीजे मोड") ->
                CopilotCommand.AI_DJ_START
            (lower.contains("skip") || lower.contains("agla")) && (lower.contains("similar") || lower.contains("vibe") || lower.contains("सिमिलर")) ->
                CopilotCommand.SKIP_AND_SIMILAR
            lower.contains("queue") || lower.contains("up next") || lower.contains("play next") ||
                lower.contains("क्यू") || lower.contains("आगे लगाओ") ->
                CopilotCommand.QUEUE_SIMILAR_NEXT
            refinement != RefinementKind.NONE -> CopilotCommand.REFINE_PLAYLIST
            isLoreQuestion -> CopilotCommand.LORE_QA
            isExplicitPlaySong -> CopilotCommand.PLAY_SONG_AND_SIMILAR
            else -> CopilotCommand.CURATE_PLAYLIST
        }

        val cleanedTokens = trimmed.split(Regex("\\s+"))
            .filter { tok ->
                val t = tok.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
                t.isNotBlank() && !NOISE_TOKENS.contains(t)
            }
        val cleanedSubject = cleanedTokens.joinToString(" ").ifBlank { targetArtist ?: targetMood ?: trimmed }

        return AiPromptIntent(
            rawPrompt = trimmed,
            cleanedSubject = cleanedSubject,
            blendMode = blendMode,
            targetLanguage = targetLanguage,
            targetMood = targetMood,
            targetArtist = targetArtist,
            requestedCount = requestedCount,
            eqPresetTarget = eqTarget,
            sleepTimerMinutes = sleepMins,
            refinementKind = refinement,
            copilotCommand = copilotCommand
        )
    }

    suspend fun processTurn(
        prompt: String,
        explicitBlendMode: AiBlendMode,
        localCatalog: List<Song>,
        currentSong: Song?,
        recentlyPlayed: List<Song>,
        favoriteSongs: List<Song>,
        userProfile: UserTasteProfile?,
        previousPlaylist: List<Song>,
        previousTitle: String?,
        onlineSearch: (suspend (String) -> List<Song>)? = null,
        lyricsSearch: (suspend (String) -> List<Song>)? = null,
        artistCatalogFetcher: (suspend (String) -> List<Song>)? = null,
        aiCommentaryGenerator: (suspend (String) -> String?)? = null
    ): AiTurnResponse {
        val intent = parsePromptIntent(
            rawPrompt = prompt,
            explicitBlendMode = explicitBlendMode,
            hasPreviousPlaylist = previousPlaylist.isNotEmpty()
        )

        // Direct system Copilot actions that do not require fetching a whole new playlist
        when (intent.copilotCommand) {
            CopilotCommand.SET_SLEEP_TIMER -> {
                val mins = intent.sleepTimerMinutes ?: 15
                return AiTurnResponse(
                    replyText = "Done! Sleep timer $mins मिनट के लिए सेट कर दिया गया है — अंत में वॉल्यूम धीरे-धीरे फेड आउट होगा।",
                    playlistTitle = previousTitle ?: "Sleep Timer",
                    actionLabel = "Sleep Timer → ${mins}m",
                    copilotAction = AiCopilotAction.SetSleepTimer(mins),
                    detectedBlendMode = intent.blendMode
                )
            }
            CopilotCommand.APPLY_EQUALIZER -> {
                val presetName = intent.eqPresetTarget ?: "Bass Boost"
                return AiTurnResponse(
                    replyText = "Equalizer को \"$presetName\" पर ट्यून कर दिया गया है। अब साउंड आउटपुट ज़्यादा रिच सुनाई देगा!",
                    playlistTitle = "EQ • $presetName",
                    actionLabel = "EQ → $presetName",
                    copilotAction = AiCopilotAction.ApplyEqualizer(presetName),
                    detectedBlendMode = intent.blendMode
                )
            }
            CopilotCommand.SAVE_CURRENT_PLAYLIST -> {
                if (previousPlaylist.isNotEmpty()) {
                    val saveTitle = previousTitle?.ifBlank { "Swarix AI Mix" } ?: "Swarix AI Mix"
                    return AiTurnResponse(
                        replyText = "\"$saveTitle\" (${previousPlaylist.size} गाने) को आपकी Library में सेव किया जा रहा है!",
                        playlistTitle = saveTitle,
                        curatedTracks = previousPlaylist.map {
                            AiCuratedTrack(it, "Saved Track", AiBlendMode.RECOMMENDED, 95)
                        },
                        actionLabel = "Saved Playlist (${previousPlaylist.size})",
                        copilotAction = AiCopilotAction.SavePlaylist(saveTitle, previousPlaylist),
                        detectedBlendMode = intent.blendMode
                    )
                }
            }
            else -> Unit
        }

        // Gather rich candidate pool (Local + Live Online + Artist Discography + Lyrics Search)
        val combinedPool = gatherCandidatePool(
            intent = intent,
            localCatalog = localCatalog,
            onlineSearch = onlineSearch,
            lyricsSearch = lyricsSearch,
            artistCatalogFetcher = artistCatalogFetcher
        )

        val dislikedIds = userProfile?.dislikedSongIds ?: emptySet()
        val playablePool = combinedPool
            .distinctBy { it.id }
            .filter { !dislikedIds.contains(it.id) }
            .ifEmpty { localCatalog }

        // Handle Lore Q&A ("Who sang this?", "Tell me about Kesariya / this artist")
        if (intent.copilotCommand == CopilotCommand.LORE_QA) {
            return buildLoreQaResponse(
                intent = intent,
                pool = playablePool,
                currentSong = currentSong,
                aiCommentaryGenerator = aiCommentaryGenerator
            )
        }

        // Handle Follow-up Playlist Refinements
        if (intent.copilotCommand == CopilotCommand.REFINE_PLAYLIST && previousPlaylist.isNotEmpty()) {
            return buildRefinedPlaylistResponse(
                intent = intent,
                previousPlaylist = previousPlaylist,
                previousTitle = previousTitle ?: "Swarix AI Mix",
                fullPool = playablePool,
                favoriteSongs = favoriteSongs,
                userProfile = userProfile
            )
        }

        // Handle AI DJ Host Launch
        if (intent.copilotCommand == CopilotCommand.AI_DJ_START) {
            val djTracks = curateSongsByMode(
                intent = intent.copy(blendMode = AiBlendMode.MIX_BLEND, requestedCount = 10),
                pool = playablePool,
                currentSong = currentSong,
                recentlyPlayed = recentlyPlayed,
                favoriteSongs = favoriteSongs,
                userProfile = userProfile,
                onlineIds = combinedPool.filter { a -> localCatalog.none { it.id == a.id } }.map { it.id }.toSet()
            )
            val songs = djTracks.map { it.song }
            return AiTurnResponse(
                replyText = "Swarix AI DJ Host चालू हो गया है! आपके फैमिलियर फेवरेट्स और नए सिमिलर गानों का लाइव मिक्स अभी शुरू हो रहा है।",
                playlistTitle = "Swarix AI DJ Session",
                curatedTracks = djTracks,
                actionLabel = "AI DJ On Air",
                copilotAction = AiCopilotAction.SetAiDjMode(AiDjMode.FULL, songs),
                detectedBlendMode = AiBlendMode.MIX_BLEND
            )
        }

        // Default or Song/Queue/Playlist Curation
        val onlineIds = combinedPool.filter { cand -> localCatalog.none { it.id == cand.id } }.map { it.id }.toSet()
        val curated = curateSongsByMode(
            intent = intent,
            pool = playablePool,
            currentSong = currentSong,
            recentlyPlayed = recentlyPlayed,
            favoriteSongs = favoriteSongs,
            userProfile = userProfile,
            onlineIds = onlineIds
        )
        val selectedSongs = curated.map { it.song }
        val playlistTitle = buildDescriptivePlaylistTitle(intent, curated, currentSong)

        val (copilotAction, actionBadge) = when (intent.copilotCommand) {
            CopilotCommand.PLAY_SONG_AND_SIMILAR -> {
                if (selectedSongs.isNotEmpty()) {
                    AiCopilotAction.PlaySongs(selectedSongs) to "Playing Now + Similar"
                } else {
                    null to null
                }
            }
            CopilotCommand.QUEUE_SIMILAR_NEXT -> {
                if (selectedSongs.isNotEmpty()) {
                    AiCopilotAction.PlayNextInQueue(selectedSongs) to "Added ${selectedSongs.size} Next in Queue"
                } else {
                    null to null
                }
            }
            CopilotCommand.SKIP_AND_SIMILAR -> {
                if (selectedSongs.isNotEmpty()) {
                    AiCopilotAction.SkipNextAndQueueSimilar(selectedSongs) to "Skipped to Similar Flow"
                } else {
                    null to null
                }
            }
            else -> null to null
        }

        val reply = buildConversationalSummary(intent, playlistTitle, curated, copilotAction)
        return AiTurnResponse(
            replyText = reply,
            playlistTitle = playlistTitle,
            curatedTracks = curated,
            actionLabel = actionBadge,
            copilotAction = copilotAction,
            detectedBlendMode = intent.blendMode
        )
    }

    private suspend fun gatherCandidatePool(
        intent: AiPromptIntent,
        localCatalog: List<Song>,
        onlineSearch: (suspend (String) -> List<Song>)?,
        lyricsSearch: (suspend (String) -> List<Song>)?,
        artistCatalogFetcher: (suspend (String) -> List<Song>)?
    ): List<Song> {
        val merged = LinkedHashMap<String, Song>()
        localCatalog.forEach { merged[it.id] = it }

        if (intent.targetArtist != null && artistCatalogFetcher != null) {
            try {
                artistCatalogFetcher(intent.targetArtist).forEach { merged.putIfAbsent(it.id, it) }
            } catch (_: Throwable) {
            }
        }

        if (onlineSearch != null) {
            val queryParts = listOfNotNull(
                intent.targetArtist,
                intent.targetLanguage,
                intent.targetMood,
                intent.cleanedSubject.takeIf { it.isNotBlank() && it != intent.targetMood && it != intent.targetArtist }
            ).distinct().joinToString(" ").trim()

            if (queryParts.length >= 2) {
                try {
                    onlineSearch(queryParts).forEach { merged.putIfAbsent(it.id, it) }
                } catch (_: Throwable) {
                }
            }
        }

        val wordCount = intent.cleanedSubject.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        if (lyricsSearch != null && (wordCount >= 3 || merged.size <= localCatalog.size)) {
            try {
                lyricsSearch(intent.cleanedSubject).forEach { s ->
                    val cur = merged[s.id]
                    if (cur != null && s.lyrics.isNotBlank()) {
                        merged[s.id] = cur.copy(lyrics = s.lyrics)
                    } else {
                        merged[s.id] = s
                    }
                }
            } catch (_: Throwable) {
            }
        }

        return merged.values.toList()
    }

    fun curateSongsByMode(
        intent: AiPromptIntent,
        pool: List<Song>,
        currentSong: Song?,
        recentlyPlayed: List<Song>,
        favoriteSongs: List<Song>,
        userProfile: UserTasteProfile?,
        onlineIds: Set<String> = emptySet()
    ): List<AiCuratedTrack> {
        if (pool.isEmpty()) return emptyList()

        // Narrow/boost pool according to explicit language, mood, artist, or subject
        val searchHits = if (intent.cleanedSubject.isNotBlank() && intent.copilotCommand != CopilotCommand.QUEUE_SIMILAR_NEXT) {
            SwarixElasticVectorSearchEngine.search(intent.cleanedSubject, pool, limit = 60).primaryHits
        } else {
            emptyList()
        }
        val searchScoreById = searchHits.associate { it.song.id to it.totalScore }
        val searchMatchedById = searchHits.associateBy { it.song.id }

        val seedSong = resolveSeedSong(intent, pool, currentSong, searchHits.map { it.song })
        val seedVec = seedSong?.let { SpotifyTwoTowerModel.encodeItemEmbedding(it) }
        val coListeners = seedSong?.let { SpotifyTwoTowerModel.getCoListeningNeighbors(it.artist).map { n -> n.lowercase() }.toSet() }
            ?: emptySet()

        val favIds = (favoriteSongs.map { it.id } + (userProfile?.likedSongIds ?: emptySet())).toSet()
        val recentIds = recentlyPlayed.map { it.id }.toSet()

        val filtered = pool.filter { song ->
            val langOk = intent.targetLanguage == null ||
                LanguageRecommendationService.inferLanguage(song).equals(intent.targetLanguage, ignoreCase = true) ||
                song.language.equals(intent.targetLanguage, ignoreCase = true) ||
                song.genre.contains(intent.targetLanguage, ignoreCase = true)
            val artistOk = intent.targetArtist == null ||
                song.artist.contains(intent.targetArtist, ignoreCase = true) ||
                (coListeners.any { song.artist.contains(it, ignoreCase = true) } && intent.blendMode == AiBlendMode.SIMILAR)

            when {
                intent.targetArtist != null && intent.blendMode != AiBlendMode.SIMILAR -> langOk && artistOk
                intent.targetLanguage != null -> langOk
                else -> true
            }
        }.ifEmpty {
            pool.filter { song ->
                intent.targetLanguage == null || LanguageRecommendationService.inferLanguage(song).equals(intent.targetLanguage, ignoreCase = true)
            }.ifEmpty { pool }
        }

        val familiarList = rankFamiliarTracks(filtered, favIds, recentIds, userProfile, intent, onlineIds)
        val similarList = rankSimilarTracks(filtered, seedSong, seedVec, coListeners, searchScoreById, searchMatchedById, intent, onlineIds)
        val recommendedList = rankRecommendedTracks(filtered, seedSong, recentlyPlayed, userProfile, intent, searchScoreById, onlineIds)

        val effectiveMode = when {
            intent.blendMode != AiBlendMode.AUTO -> intent.blendMode
            intent.targetArtist != null && searchHits.isEmpty() -> AiBlendMode.SIMILAR
            else -> AiBlendMode.MIX_BLEND
        }

        val targetLimit = intent.requestedCount.coerceIn(4, 20)
        return when (effectiveMode) {
            AiBlendMode.FAMILIAR -> enforceArtistVariety(familiarList, intent.targetArtist != null).take(targetLimit)
            AiBlendMode.SIMILAR -> {
                val base = if (seedSong != null && intent.copilotCommand == CopilotCommand.PLAY_SONG_AND_SIMILAR) {
                    val seedItem = AiCuratedTrack(seedSong, "Requested Track", AiBlendMode.SIMILAR, 99, onlineIds.contains(seedSong.id))
                    (listOf(seedItem) + similarList.filterNot { it.song.id == seedSong.id })
                } else {
                    similarList
                }
                enforceArtistVariety(base, intent.targetArtist != null).take(targetLimit)
            }
            AiBlendMode.RECOMMENDED -> enforceArtistVariety(recommendedList, intent.targetArtist != null).take(targetLimit)
            AiBlendMode.MIX_BLEND, AiBlendMode.AUTO -> {
                val effectiveCap = minOf(targetLimit, filtered.size)
                val famHalf = (effectiveCap / 2).coerceAtLeast(1)
                val selectedFam = familiarList.take(famHalf)
                val usedIds = selectedFam.map { it.song.id }.toMutableSet()
                val simPool = (similarList + recommendedList).filter { usedIds.add(it.song.id) }
                val blended = ArrayList<AiCuratedTrack>(effectiveCap)
                var fIdx = 0
                var sIdx = 0
                while (blended.size < targetLimit && (fIdx < selectedFam.size || sIdx < simPool.size)) {
                    if (fIdx < selectedFam.size) {
                        val f = selectedFam[fIdx++]
                        blended.add(f.copy(modeTag = AiBlendMode.FAMILIAR))
                    }
                    if (blended.size < targetLimit && sIdx < simPool.size) {
                        val s = simPool[sIdx++]
                        blended.add(s)
                    }
                }
                enforceArtistVariety(blended, allowSameArtist = intent.targetArtist != null).take(targetLimit)
            }
        }
    }

    private fun rankFamiliarTracks(
        pool: List<Song>,
        favIds: Set<String>,
        recentIds: Set<String>,
        userProfile: UserTasteProfile?,
        intent: AiPromptIntent,
        onlineIds: Set<String>
    ): List<AiCuratedTrack> {
        return pool.map { song ->
            val isFav = song.isFavorite || favIds.contains(song.id)
            val isRecent = recentIds.contains(song.id)
            val moodBonus = if (intent.targetMood != null && song.mood.contains(intent.targetMood, ignoreCase = true)) 35.0 else 0.0
            val primaryArtist = AudioSimilarityService.tokenizeArtists(song.artist).firstOrNull().orEmpty()
            val artistAffinity = (userProfile?.artistAffinities?.get(primaryArtist) ?: 0.0) * 30.0
            val score = (if (isFav) 70.0 else 0.0) +
                (if (isRecent) 25.0 else 0.0) +
                (song.playCount.coerceAtMost(20) * 5.0) +
                artistAffinity + moodBonus
            val pct = (65 + (score / 2.2)).toInt().coerceIn(70, 99)
            val reason = when {
                isFav -> "Familiar Favorite ❤️"
                song.playCount >= 3 -> "Played ${song.playCount}x"
                artistAffinity > 10.0 -> "Artist You Play Often"
                isRecent -> "Recently Enjoyed"
                else -> "Familiar Vibe"
            }
            AiCuratedTrack(song, reason, AiBlendMode.FAMILIAR, pct, onlineIds.contains(song.id)) to score
        }.sortedByDescending { it.second }.map { it.first }
    }

    private fun rankSimilarTracks(
        pool: List<Song>,
        seedSong: Song?,
        seedVec: FloatArray?,
        coListeners: Set<String>,
        searchScoreById: Map<String, Float>,
        searchMatchedById: Map<String, com.example.core.search.ElasticVectorHit>,
        intent: AiPromptIntent,
        onlineIds: Set<String>
    ): List<AiCuratedTrack> {
        return pool.map { song ->
            val denseSim = if (seedVec != null) {
                SpotifyTwoTowerModel.cosineDot(seedVec, SpotifyTwoTowerModel.encodeItemEmbedding(song)).coerceIn(0.0, 1.0)
            } else 0.55
            val sameArtist = seedSong != null && song.artist.contains(seedSong.artist.split(",").first().trim(), ignoreCase = true)
            val isCoListener = coListeners.any { song.artist.contains(it, ignoreCase = true) }
            val moodMatch = intent.targetMood != null && song.mood.contains(intent.targetMood, ignoreCase = true)
            val seedMoodMatch = seedSong != null && seedSong.mood.isNotBlank() && song.mood.equals(seedSong.mood, ignoreCase = true)
            val elasticScore = (searchScoreById[song.id] ?: 0f) / 140.0
            val lyricHit = searchMatchedById[song.id]?.matchedSnippet

            val combined = denseSim * 65.0 +
                (if (sameArtist) 18.0 else if (isCoListener) 16.0 else 0.0) +
                (if (moodMatch || seedMoodMatch) 14.0 else 0.0) +
                elasticScore * 35.0
            val pct = (denseSim * 100.0).toInt().coerceIn(72, 99)
            val reason = when {
                !lyricHit.isNullOrBlank() -> "Lyrics Match • $pct%"
                seedSong != null && sameArtist -> "$pct% Similar to ${seedSong.title}"
                seedSong != null && isCoListener -> "Co-Listened w/ ${seedSong.artist.split(",").first().trim()}"
                seedSong != null -> "$pct% Sonic Match to ${seedSong.title}"
                moodMatch -> "${intent.targetMood} Flow • $pct%"
                onlineIds.contains(song.id) -> "Online Discovery • $pct%"
                else -> "Similar Vibe • $pct%"
            }
            AiCuratedTrack(song, reason, AiBlendMode.SIMILAR, pct, onlineIds.contains(song.id)) to combined
        }.sortedByDescending { it.second }.map { it.first }
    }

    private fun rankRecommendedTracks(
        pool: List<Song>,
        seedSong: Song?,
        recentlyPlayed: List<Song>,
        userProfile: UserTasteProfile?,
        intent: AiPromptIntent,
        searchScoreById: Map<String, Float>,
        onlineIds: Set<String>
    ): List<AiCuratedTrack> {
        val ctx = RecommendationContext(
            currentSong = seedSong,
            sessionHistory = recentlyPlayed,
            userProfile = userProfile,
            filter = RecommendationFilter.ALL,
            radioMode = RadioMode.MOOD_RADIO,
            explicitMood = intent.targetMood,
            explicitPreferredLanguages = setOfNotNull(intent.targetLanguage),
            personalizationEnabled = true,
            timeSlot = MoodRecommendationService.currentTimeSlot()
        )
        val rankedSongs = SmartRecommendationEngine.recommendForContext(
            pool = pool,
            context = ctx,
            limit = pool.size.coerceIn(10, 40),
            deterministic = false
        ).ifEmpty { pool }

        val bartSnapshot = SpotifyBaRTBanditService.buildSnapshot(pool.associateBy { it.id })

        return rankedSongs.sortedByDescending { s ->
            val sBoost = (searchScoreById[s.id] ?: 0f) * 0.45f
            val onlineBoost = if (onlineIds.contains(s.id) && searchScoreById.containsKey(s.id)) 22f else 0f
            val bart = SpotifyBaRTBanditService.scoreTrack(s, bartSnapshot, deterministic = true).combinedBanditScore * 20.0
            sBoost + onlineBoost + bart.toFloat()
        }.mapIndexed { idx, song ->
            val pct = (96 - idx * 2).coerceIn(74, 98)
            val reason = when {
                onlineIds.contains(song.id) -> "Fresh Online Gem • $pct%"
                intent.targetMood != null -> "Recommended for ${intent.targetMood}"
                else -> "Two-Tower Pick • $pct%"
            }
            AiCuratedTrack(song, reason, AiBlendMode.RECOMMENDED, pct, onlineIds.contains(song.id))
        }
    }

    private suspend fun buildLoreQaResponse(
        intent: AiPromptIntent,
        pool: List<Song>,
        currentSong: Song?,
        aiCommentaryGenerator: (suspend (String) -> String?)?
    ): AiTurnResponse {
        val searchHits = SwarixElasticVectorSearchEngine.search(intent.cleanedSubject, pool, limit = 8).primaryHits
        val focusSong = if (intent.rawPrompt.lowercase().let { it.contains("this song") || it.contains("ये गाना") || it.contains("abhi") || it.contains("चल रहा") }) {
            currentSong ?: searchHits.firstOrNull()?.song
        } else {
            searchHits.firstOrNull()?.song ?: currentSong
        }
        val focusArtistName = intent.targetArtist
            ?: focusSong?.artist
            ?: intent.cleanedSubject.ifBlank { "Swarix Catalog" }

        val relatedTracks = if (focusSong != null) {
            val seedVec = SpotifyTwoTowerModel.encodeItemEmbedding(focusSong)
            val related = pool.filter { it.id != focusSong.id }
                .sortedByDescending { SpotifyTwoTowerModel.cosineDot(seedVec, SpotifyTwoTowerModel.encodeItemEmbedding(it)) }
                .take(4)
            listOf(focusSong) + related
        } else {
            pool.filter { it.artist.contains(focusArtistName, ignoreCase = true) }.take(5)
        }

        val curated = relatedTracks.mapIndexed { idx, s ->
            AiCuratedTrack(s, if (idx == 0) "Featured Track" else "Related Artist/Vibe", AiBlendMode.SIMILAR, (97 - idx * 3).coerceIn(75, 99))
        }

        val geminiFact = if (aiCommentaryGenerator != null) {
            val factPrompt = buildString {
                append("Answer concisely in Hindi-English mix (Hinglish, 2-3 sentences max) about this music question: \"${intent.rawPrompt}\". ")
                if (focusSong != null) {
                    append("Song: '${focusSong.title}', Artist: '${focusSong.artist}', Album: '${focusSong.album}', Genre: '${focusSong.genre}', Mood: '${focusSong.mood}', Year: ${focusSong.releaseYear ?: "Recent"}. ")
                }
                append("Keep it accurate and engaging.")
            }
            try {
                aiCommentaryGenerator(factPrompt)?.trim()?.takeIf { it.isNotBlank() }
            } catch (_: Throwable) {
                null
            }
        } else null

        val coArtists = SpotifyTwoTowerModel.getCoListeningNeighbors(focusArtistName).take(3)
        val fallbackReply = if (focusSong != null) {
            val albumText = focusSong.album.takeIf { it.isNotBlank() } ?: "Single Release"
            val yearText = focusSong.releaseYear?.let { " ($it)" } ?: ""
            val coText = if (coArtists.isNotEmpty()) "\nमिलते-जुलते आर्टिस्ट्स: ${coArtists.joinToString(", ")}।" else ""
            "🎵 **${focusSong.title}** — इसे **${focusSong.artist}** ने गाया है (एल्बम: *$albumText*$yearText • मूड: ${focusSong.mood.ifBlank { focusSong.genre }})$coText\nनीचे इससे जुड़े सिमिलर गाने भी दिए हैं:"
        } else {
            "🎤 **$focusArtistName** के लोकप्रिय ट्रैक और मिलते-जुलते सिमिलर आर्टिस्ट्स (${coArtists.ifEmpty { listOf("Bollywood", "Desi Hits") }.joinToString(", ")}) नीचे तैयार हैं!"
        }

        return AiTurnResponse(
            replyText = geminiFact ?: fallbackReply,
            playlistTitle = if (focusSong != null) "${focusSong.title} • Artist & Info" else "Best of $focusArtistName",
            curatedTracks = curated,
            isLoreAnswer = true,
            detectedBlendMode = AiBlendMode.SIMILAR
        )
    }

    private fun buildRefinedPlaylistResponse(
        intent: AiPromptIntent,
        previousPlaylist: List<Song>,
        previousTitle: String,
        fullPool: List<Song>,
        favoriteSongs: List<Song>,
        userProfile: UserTasteProfile?
    ): AiTurnResponse {
        val prevIds = previousPlaylist.map { it.id }.toSet()
        val updatedSongs: List<AiCuratedTrack> = when (intent.refinementKind) {
            RefinementKind.REMOVE_PARTY -> {
                val kept = previousPlaylist.filterNot {
                    it.mood.contains("Party", ignoreCase = true) || it.genre.contains("Dance", ignoreCase = true)
                }
                kept.map { AiCuratedTrack(it, "Kept (Softened)", intent.blendMode, 92) }
            }
            RefinementKind.SLOWER_SOFTER -> {
                val softCandidates = (previousPlaylist + fullPool).distinctBy { it.id }
                    .filter {
                        it.mood.contains("Chill", true) || it.mood.contains("Sad", true) ||
                            it.mood.contains("Calm", true) || it.mood.contains("Relax", true) ||
                            it.mood.contains("Romance", true) || it.genre.contains("Acoustic", true)
                    }
                    .take(intent.requestedCount.coerceAtLeast(previousPlaylist.size.coerceIn(6, 12)))
                softCandidates.map { AiCuratedTrack(it, "Soft / Slow Vibe", AiBlendMode.SIMILAR, 94) }
            }
            RefinementKind.FASTER_ENERGETIC -> {
                val fastCandidates = (previousPlaylist + fullPool).distinctBy { it.id }
                    .filter {
                        it.mood.contains("Workout", true) || it.mood.contains("Party", true) ||
                            it.mood.contains("Energy", true) || it.mood.contains("Happy", true)
                    }
                    .take(intent.requestedCount.coerceAtLeast(previousPlaylist.size.coerceIn(6, 12)))
                fastCandidates.map { AiCuratedTrack(it, "High Energy Boost", AiBlendMode.SIMILAR, 94) }
            }
            RefinementKind.MORE_FAMILIAR -> {
                val favIds = (favoriteSongs.map { it.id } + (userProfile?.likedSongIds ?: emptySet())).toSet()
                val moreFam = fullPool.filter { !prevIds.contains(it.id) }
                    .sortedByDescending { (if (it.isFavorite || favIds.contains(it.id)) 50 else 0) + it.playCount }
                    .take(4)
                val combined = previousPlaylist + moreFam
                combined.map {
                    AiCuratedTrack(
                        it,
                        if (it.isFavorite || favIds.contains(it.id)) "Familiar Favorite" else "Added Track",
                        AiBlendMode.FAMILIAR,
                        93
                    )
                }
            }
            RefinementKind.MORE_FRESH, RefinementKind.ADD_MORE -> {
                val countToAdd = Regex("\\b(\\d{1,2})\\b").find(intent.rawPrompt)?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(2, 10) ?: 4
                val langFilteredPool = fullPool.filter { cand ->
                    !prevIds.contains(cand.id) &&
                        (intent.targetLanguage == null || LanguageRecommendationService.inferLanguage(cand).equals(intent.targetLanguage, ignoreCase = true)) &&
                        (intent.targetArtist == null || cand.artist.contains(intent.targetArtist, ignoreCase = true))
                }.ifEmpty { fullPool.filter { !prevIds.contains(it.id) } }

                val seed = previousPlaylist.firstOrNull()
                val seedVec = seed?.let { SpotifyTwoTowerModel.encodeItemEmbedding(it) }
                val additions = langFilteredPool
                    .sortedByDescending { cand ->
                        if (seedVec != null) SpotifyTwoTowerModel.cosineDot(seedVec, SpotifyTwoTowerModel.encodeItemEmbedding(cand)) else 0.5
                    }
                    .take(countToAdd)

                val all = previousPlaylist + additions
                all.map { s ->
                    AiCuratedTrack(
                        s,
                        if (prevIds.contains(s.id)) "Existing Track" else "Added (${intent.targetLanguage ?: "Similar"})",
                        AiBlendMode.RECOMMENDED,
                        94
                    )
                }
            }
            RefinementKind.NONE -> previousPlaylist.map { AiCuratedTrack(it, "Curated Track", intent.blendMode, 90) }
        }

        val refinedTitle = if (intent.targetLanguage != null && !previousTitle.contains(intent.targetLanguage, ignoreCase = true)) {
            "$previousTitle + ${intent.targetLanguage}"
        } else {
            previousTitle
        }

        return AiTurnResponse(
            replyText = "प्लेलिस्ट अपडेट कर दी गई है! अब \"$refinedTitle\" में ${updatedSongs.size} गाने तैयार हैं।",
            playlistTitle = refinedTitle,
            curatedTracks = updatedSongs,
            actionLabel = "Refined Playlist (${updatedSongs.size})",
            detectedBlendMode = intent.blendMode
        )
    }

    private fun resolveSeedSong(
        intent: AiPromptIntent,
        pool: List<Song>,
        currentSong: Song?,
        searchTop: List<Song>
    ): Song? {
        if (intent.copilotCommand == CopilotCommand.QUEUE_SIMILAR_NEXT && currentSong != null) return currentSong
        if (intent.rawPrompt.lowercase().let { it.contains("this song") || it.contains("abhi") || it.contains("is gaane") || it.contains("iske jais") }) {
            if (currentSong != null) return currentSong
        }
        return searchTop.firstOrNull()
            ?: intent.targetArtist?.let { artist -> pool.firstOrNull { it.artist.contains(artist, ignoreCase = true) } }
            ?: currentSong
            ?: pool.firstOrNull()
    }

    private fun enforceArtistVariety(items: List<AiCuratedTrack>, allowSameArtist: Boolean): List<AiCuratedTrack> {
        if (allowSameArtist || items.size <= 4) return items
        val counts = HashMap<String, Int>()
        val primary = ArrayList<AiCuratedTrack>(items.size)
        val overflow = ArrayList<AiCuratedTrack>()
        for (item in items) {
            val primaryArtist = item.song.artist.split(",", "&", "feat.").firstOrNull()?.trim()?.lowercase().orEmpty()
            val c = counts[primaryArtist] ?: 0
            if (c < 2) {
                primary.add(item)
                counts[primaryArtist] = c + 1
            } else {
                overflow.add(item)
            }
        }
        return (primary + overflow).distinctBy { it.song.id }
    }

    private fun detectLanguage(lower: String): String? = when {
        lower.contains("haryanvi") || lower.contains("हरियाणवी") || lower.contains("ragni") ||
            lower.contains("masoom") || lower.contains("nyoliwala") || lower.contains("chhaniwala") ||
            lower.contains("pranjal") || lower.contains("renuka") || lower.contains("bintu") -> "Haryanvi"
        lower.contains("punjabi") || lower.contains("पंजाबी") || lower.contains("bhangra") -> "Punjabi"
        lower.contains("english") || lower.contains("hollywood") || lower.contains("अंग्रेज़ी") -> "English"
        lower.contains("bollywood") || lower.contains("hindi") || lower.contains("हिंदी") || lower.contains("बॉलीवुड") -> "Hindi"
        else -> null
    }

    private fun detectMood(lower: String): String? {
        SwarixMood.fromString(lower)?.let { return it.displayName }
        return when {
            lower.contains("जिम") || lower.contains("वर्कआउट") || lower.contains("दौड़") -> "Workout"
            lower.contains("ड्राइव") || lower.contains("रात") -> "Chill"
            lower.contains("प्यार") || lower.contains("रोमांटिक") -> "Romantic"
            lower.contains("उदास") || lower.contains("दर्द") || lower.contains("सैड") -> "Sad"
            lower.contains("पार्टी") || lower.contains("नाच") || lower.contains("डांस") -> "Party"
            lower.contains("भजन") || lower.contains("भक्ति") -> "Devotional"
            lower.contains("पढ़ाई") || lower.contains("स्टडी") || lower.contains("फ़ोकस") -> "Focus"
            else -> null
        }
    }

    private fun detectEqualizerTarget(lower: String): String? {
        val mentionsEq = lower.contains("equalizer") || lower.contains("eq") || lower.contains("preset") ||
            lower.contains("इक्वलाइज़र") || lower.contains("बेस बूस्ट") || lower.contains("bass boost") ||
            lower.contains("bass heavy")
        if (!mentionsEq) return null
        return when {
            lower.contains("bass") || lower.contains("बेस") -> "Bass Boost"
            lower.contains("acoustic") -> "Acoustic"
            lower.contains("vocal") -> "Vocal"
            lower.contains("party") -> "Party"
            lower.contains("rock") -> "Rock"
            lower.contains("pop") -> "Pop"
            lower.contains("classical") -> "Classical"
            lower.contains("jazz") -> "Jazz"
            lower.contains("flat") || lower.contains("reset") -> "Flat"
            else -> EqualizerPresets.resolvePreset("Bass Boost")?.name ?: "Bass Boost"
        }
    }

    private fun resolveArtistFromPrompt(prompt: String): String? {
        ArtistCatalogRegistry.findExactOrCloseArtist(prompt)?.let { return it.name }
        val words = prompt.replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.length >= 3 && !NOISE_TOKENS.contains(it.lowercase()) }
        // Try sliding 3-word, 2-word, and 1-word spans to locate singer names inside long Hindi/Hinglish sentences
        for (window in listOf(3, 2, 1)) {
            if (words.size >= window) {
                for (i in 0..(words.size - window)) {
                    val candidate = words.subList(i, i + window).joinToString(" ")
                    val exactOrClose = ArtistCatalogRegistry.findExactOrCloseArtist(candidate)
                    if (exactOrClose != null) return exactOrClose.name
                }
            }
        }
        return null
    }

    private fun buildDescriptivePlaylistTitle(
        intent: AiPromptIntent,
        curated: List<AiCuratedTrack>,
        currentSong: Song?
    ): String {
        val prefix = listOfNotNull(intent.targetArtist, intent.targetLanguage, intent.targetMood)
            .distinct()
            .joinToString(" ")
        val modeLabel = when (intent.blendMode) {
            AiBlendMode.FAMILIAR -> "Familiar Favorites"
            AiBlendMode.SIMILAR -> if (currentSong != null && intent.targetArtist == null) "Similar to ${currentSong.title}" else "Similar Radio"
            AiBlendMode.MIX_BLEND -> "50/50 Familiar & New Blend"
            AiBlendMode.RECOMMENDED -> "AI Recommended Mix"
            AiBlendMode.AUTO -> "Smart AI Mix"
        }
        return if (prefix.isNotBlank()) "$prefix • $modeLabel" else modeLabel
    }

    private fun buildConversationalSummary(
        intent: AiPromptIntent,
        playlistTitle: String,
        curated: List<AiCuratedTrack>,
        action: AiCopilotAction?
    ): String {
        if (curated.isEmpty()) {
            return "मुझे \"${intent.rawPrompt}\" से जुड़ा कोई सटीक गाना नहीं मिला, लेकिन आप किसी आर्टिस्ट या मूड का नाम बोलकर दोबारा पूछ सकते हैं।"
        }
        val modeDesc = when (intent.blendMode) {
            AiBlendMode.FAMILIAR -> "आपके सबसे ज़्यादा सुने गए और पसंदीदा (Familiar) गाने"
            AiBlendMode.SIMILAR -> "सोनिक वाइब और मूड से मिलते-जुलते (Similar) गाने"
            AiBlendMode.RECOMMENDED -> "Spotify Two-Tower & BaRT के आधार पर Recommended गाने"
            AiBlendMode.MIX_BLEND, AiBlendMode.AUTO -> "आपके पसंदीदा (Familiar) + सिमिलर/नए गानों का स्मार्ट मिक्स"
        }
        val actionSuffix = when (action) {
            is AiCopilotAction.PlaySongs -> " पहला गाना अभी प्ले हो रहा है और बाकी सिमिलर गाने क्यू में लगा दिए गए हैं!"
            is AiCopilotAction.PlayNextInQueue -> " ये गाने आपके करंट सॉन्ग के तुरंत बाद क्यू में जोड़ दिए गए हैं!"
            is AiCopilotAction.SkipNextAndQueueSimilar -> " अगले सिमिलर ट्रैक पर स्विच कर दिया गया है!"
            else -> " नीचे किसी भी गाने को प्ले करें, हटाएँ या बोलें \"5 और जोड़ो\" / \"Save Playlist\"।"
        }
        return "\"$playlistTitle\" ($modeDesc — ${curated.size} ट्रैक) तैयार है!$actionSuffix"
    }
}
