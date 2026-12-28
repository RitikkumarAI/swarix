package com.example.core.recommendation

import android.util.Log
import com.example.core.model.Song
import com.example.data.local.SongEntity
import com.example.data.remote.JioSaavnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-Source Candidate Generation Service.
 *
 * Retrieves recommendation candidates from:
 * 1. Eligible Local + Room Database Catalog
 * 2. Cached Online Discovery Pool (LRU-like TTL cache to minimize redundant API calls)
 * 3. Diversified Paged JioSaavn Discovery Queries (rotating query & page indices so online
 *    radio doesn't return the exact same 10 songs repeatedly!)
 */
object CandidateGenerationService {

    private const val TAG = "CandidateGenService"
    private const val CACHE_TTL_MS = 10 * 60 * 1000L // 10 minutes

    private data class CachedDiscovery(
        val songs: List<Song>,
        val timestampMs: Long
    )

    private val queryCache = ConcurrentHashMap<String, CachedDiscovery>()
    private val pageCursorBySeed = ConcurrentHashMap<String, Int>()

    /**
     * Generates diverse online candidates for a seed track, language, or mood/genre,
     * rotating queries & page numbers across consecutive requests to avoid returning
     * the same static 4-5 songs.
     */
    suspend fun fetchDiverseOnlineCandidates(
        baseSong: Song?,
        targetLanguage: String? = null,
        targetMood: String? = null,
        targetGenre: String? = null,
        radioMode: RadioMode = RadioMode.SONG_RADIO,
        limit: Int = 25,
        forceNextPage: Boolean = true
    ): List<Song> = withContext(Dispatchers.IO) {
        val queries = buildDiscoveryQueries(baseSong, targetLanguage, targetMood, targetGenre, radioMode)
        if (queries.isEmpty()) return@withContext emptyList()

        val seedKey = "${baseSong?.id ?: ""}_${targetLanguage ?: ""}_${targetMood ?: ""}_${radioMode.name}"
        val currentPage = if (forceNextPage) {
            val prev = pageCursorBySeed[seedKey] ?: 0
            val next = (prev % 3) + 1 // Rotate pages 1 -> 2 -> 3
            pageCursorBySeed[seedKey] = next
            next
        } else 1

        val targetQueries = queries.take(5)
        val batchResults = coroutineScope {
            targetQueries.mapIndexed { idx, query ->
                async {
                    val pageForQuery = ((currentPage + idx - 1) % 3) + 1
                    val cacheKey = "${query.lowercase()}_p$pageForQuery"
                    val cached = queryCache[cacheKey]
                    if (cached != null && (System.currentTimeMillis() - cached.timestampMs) < CACHE_TTL_MS) {
                        cached.songs
                    } else {
                        try {
                            val entities = JioSaavnService.searchSongs(query, limit = 20, page = pageForQuery)
                            val mapped = entities.map { entityToDomain(it, baseSong, targetMood, targetGenre, targetLanguage) }
                            if (mapped.isNotEmpty()) {
                                queryCache[cacheKey] = CachedDiscovery(mapped, System.currentTimeMillis())
                            }
                            mapped
                        } catch (e: Exception) {
                            Log.w(TAG, "Online candidate fetch failed for '$query': ${e.message}")
                            emptyList()
                        }
                    }
                }
            }.awaitAll()
        }

        val collected = mutableListOf<Song>()
        val seenIds = mutableSetOf<String>()
        val seenBaseTitles = mutableSetOf<String>()
        val baseTitle = baseSong?.let { AudioSimilarityService.normalizeBaseTitle(it.title) }.orEmpty()
        if (baseTitle.length >= 3) seenBaseTitles.add(baseTitle)

        for (results in batchResults) {
            for (song in results.sortedBy { if (AudioSimilarityService.isLowQualityRemixOrEdit(it)) 1 else 0 }) {
                if (collected.size >= limit * 2) break
                if (song.id == baseSong?.id || !seenIds.add(song.id)) continue
                val candBase = AudioSimilarityService.normalizeBaseTitle(song.title)
                if (candBase.length >= 3 && !seenBaseTitles.add(candBase)) continue
                collected.add(song)
            }
        }

        collected.take(limit)
    }

    private fun buildDiscoveryQueries(
        baseSong: Song?,
        targetLanguage: String?,
        targetMood: String?,
        targetGenre: String?,
        radioMode: RadioMode
    ): List<String> {
        val queries = mutableListOf<String>()
        val lang = targetLanguage?.takeIf { it.isNotBlank() && it != "Unknown" }
            ?: baseSong?.let { LanguageRecommendationService.inferLanguage(it).takeIf { l -> l != "Unknown" } }
            ?: "Hindi"

        val moodStr = targetMood?.takeIf { it.isNotBlank() }
            ?: baseSong?.let { MoodRecommendationService.resolveMood(it).displayName }
            ?: "Romantic"

        val cleanArtist = baseSong?.artist
            ?.split(",", "&", "feat.", "ft.")
            ?.firstOrNull()
            ?.trim()
            .orEmpty()

        when (radioMode) {
            RadioMode.ARTIST_RADIO -> {
                if (cleanArtist.isNotBlank()) {
                    queries.add("$cleanArtist top songs")
                    queries.add("$cleanArtist best hits")
                }
                queries.add("similar to $cleanArtist $lang")
            }
            RadioMode.MOOD_RADIO -> {
                queries.add("$lang ${moodStr.lowercase()} songs")
                queries.add("best ${moodStr.lowercase()} $lang hits")
                if (cleanArtist.isNotBlank()) queries.add("$cleanArtist ${moodStr.lowercase()}")
            }
            RadioMode.GENRE_RADIO -> {
                val g = targetGenre ?: baseSong?.genre ?: "Pop"
                queries.add("$lang $g songs")
                queries.add("best $g hits")
            }
            else -> {
                val cluster = baseSong?.let { SmartRecommendationEngine.findMatchingCluster(it) }
                if (cleanArtist.isNotBlank() && cleanArtist != "Various Artists") {
                    queries.add("$cleanArtist ${moodStr.lowercase()} hits")
                    SpotifyTwoTowerModel.getCoListeningNeighbors(cleanArtist).take(2).forEach { peer ->
                        queries.add("$peer songs")
                    }
                    queries.add("$cleanArtist radio")
                }
                when (cluster?.name) {
                    "BOLLYWOOD_ROMANTIC" -> {
                        queries.add("best bollywood romantic songs")
                        queries.add("hindi love acoustic melodies")
                    }
                    "BOLLYWOOD_SAD_HEARTBREAK" -> {
                        queries.add("bollywood heartbreak sad songs")
                        queries.add("hindi emotional soulful hits")
                    }
                    "PUNJABI_ROMANTIC_ACOUSTIC" -> {
                        queries.add("punjabi romantic acoustic songs")
                        queries.add("punjabi love hits")
                    }
                    "PUNJABI_HIPHOP_PARTY" -> {
                        queries.add("punjabi hip hop party hits")
                        queries.add("latest punjabi bhangra bass")
                    }
                    "HARYANVI_FOLK_BEATS" -> {
                        queries.add("haryanvi hit songs")
                        queries.add("latest haryanvi dj songs")
                    }
                    "INDIAN_INDIE_POP" -> {
                        queries.add("indian indie romantic acoustic hits")
                        queries.add("hindi indie chill songs")
                    }
                    "SOUTH_INDIAN_FILMI" -> {
                        queries.add("$lang hit songs")
                        queries.add("latest ${lang.lowercase()} melody hits")
                    }
                    "DESI_RAP_HIPHOP" -> {
                        queries.add("indian hip hop rap hits")
                        queries.add("desi rap workout playlist")
                    }
                    "GLOBAL_POP_HOLLYWOOD" -> {
                        queries.add("english pop hits radio")
                        queries.add("top global synthwave dance pop")
                    }
                    "LOFI_FOCUS_AMBIENT" -> {
                        queries.add("lofi study focus instrumental beats")
                        queries.add("ambient deep focus music")
                    }
                    else -> {
                        queries.add("$lang ${moodStr.lowercase()} songs")
                        if (!targetGenre.isNullOrBlank()) queries.add("$targetGenre songs")
                    }
                }
            }
        }
        return queries.distinct()
    }

    private fun entityToDomain(
        entity: SongEntity,
        baseSong: Song?,
        targetMood: String?,
        targetGenre: String?,
        targetLanguage: String?
    ): Song {
        val resolvedLang = when {
            entity.language.isNotBlank() && entity.language != "Unknown" -> entity.language
            !targetLanguage.isNullOrBlank() && targetLanguage != "Unknown" -> targetLanguage
            baseSong != null -> LanguageRecommendationService.inferLanguage(baseSong).takeIf { it != "Unknown" } ?: ""
            else -> ""
        }
        val resolvedMood = if (entity.mood.isNotBlank() && entity.mood != "Chill") {
            entity.mood
        } else {
            targetMood ?: baseSong?.mood ?: "Chill"
        }
        val resolvedGenre = if (entity.genre.isNotBlank() && entity.genre != "Bollywood / Pop") {
            entity.genre
        } else {
            targetGenre ?: baseSong?.genre ?: "Pop"
        }
        return Song(
            id = entity.id,
            title = entity.title,
            artist = entity.artist,
            album = entity.album,
            durationMs = entity.durationMs,
            contentUri = entity.contentUri,
            artworkUri = entity.artworkUri,
            genre = resolvedGenre,
            mood = resolvedMood,
            lyrics = entity.lyrics,
            isFavorite = entity.isFavorite,
            playCount = entity.playCount,
            dateAdded = entity.dateAdded,
            isLocal = entity.isLocal,
            language = resolvedLang,
            subgenre = entity.subgenre.ifBlank { resolvedGenre },
            releaseYear = entity.releaseYear,
            isAvailable = entity.isAvailable
        )
    }
}
