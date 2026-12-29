package com.example.data.remote

import android.util.Log
import com.example.data.local.SongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

data class RemoteArtistAlbum(
    val id: String,
    val title: String,
    val artworkUri: String,
    val tracks: List<SongEntity>
)

data class RemoteArtistPlaylist(
    val id: String,
    val title: String,
    val description: String,
    val coverUri: String,
    val tracks: List<SongEntity>
)

data class LrclibMatch(
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationMs: Long,
    val lyricsText: String,
    val matchedSnippet: String
)

data class ArtistCompleteCatalog(
    val artistName: String,
    val artworkUri: String,
    val songs: List<SongEntity>,
    val albums: List<RemoteArtistAlbum>,
    val playlists: List<RemoteArtistPlaylist>
)

object JioSaavnService {
    private const val TAG = "JioSaavnService"
    private const val DES_KEY = "38346591"
    private const val BASE_URL = "https://www.jiosaavn.com/api.php"
    private const val AUDIUS_API_BASE = "https://discoveryprovider.audius.co/v1"
    private const val APPLE_RSS_BASE = "https://rss.marketingtools.apple.com/api/v2"
    private const val CHROME_UA = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    private const val CACHE_TTL_MS = 3 * 60 * 1000L
    private const val ARTIST_CACHE_TTL_MS = 10 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .dns(object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> {
                return java.net.InetAddress.getAllByName(hostname)
                    .sortedBy { if (it is java.net.Inet4Address) 0 else 1 }
            }
        })
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var liveChartsCache: CachedSearch? = null

    private data class CachedSearch(
        val songs: List<SongEntity>,
        val timestampMs: Long
    )

    private data class CachedArtistCatalog(
        val catalog: ArtistCompleteCatalog,
        val timestampMs: Long
    )

    private val searchCache = ConcurrentHashMap<String, CachedSearch>()
    private val artistCatalogCache = ConcurrentHashMap<String, CachedArtistCatalog>()
    private val artistPortraitCache = ConcurrentHashMap<String, String>()
    private val portraitSemaphore = kotlinx.coroutines.sync.Semaphore(4)
    private val portraitIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var portraitCacheFile: File? = null
    @Volatile private var portraitSaveJob: Job? = null
    @Volatile private var portraitInitialized = false
    @Volatile private var scClientId: String = ""
    @Volatile private var scClientTsMs: Long = 0L

    fun initPortraitCache(context: android.content.Context) {
        if (portraitInitialized) return
        portraitInitialized = true
        val appCtx = context.applicationContext
        val cacheFile = File(appCtx.filesDir, "artist_portraits_v2.json")
        portraitCacheFile = cacheFile
        if (cacheFile.exists()) {
            try {
                val json = JSONObject(cacheFile.readText())
                val keys = json.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val str = json.optString(k, "")
                    if (str.isNotBlank() && !str.contains("wikimedia") && !str.contains("unsplash")) {
                        artistPortraitCache[k] = str
                    }
                }
                return
            } catch (_: Exception) {
            }
        }
        // One-time migration from legacy SharedPreferences without ever calling SharedPreferences.apply() again
        try {
            val prefs = appCtx.getSharedPreferences("swarix_artist_portraits", android.content.Context.MODE_PRIVATE)
            var migratedAny = false
            prefs.all.forEach { (k, v) ->
                val str = v as? String
                if (!str.isNullOrBlank() && !str.contains("wikimedia") && !str.contains("unsplash")) {
                    artistPortraitCache[k] = str
                    migratedAny = true
                }
            }
            if (migratedAny) {
                schedulePortraitPersist()
            }
        } catch (_: Exception) {
        }
    }

    private fun schedulePortraitPersist() {
        val file = portraitCacheFile ?: return
        portraitSaveJob?.cancel()
        portraitSaveJob = portraitIoScope.launch {
            delay(1_200L)
            try {
                val json = JSONObject()
                artistPortraitCache.entries.forEach { (k, v) ->
                    if (v.isNotBlank()) json.put(k, v)
                }
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(json.toString())
                if (!tmp.renameTo(file)) {
                    file.writeText(json.toString())
                    tmp.delete()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun getCachedArtistPortrait(artistName: String): String {
        val raw = artistPortraitCache[artistName.trim().lowercase()].orEmpty()
        return upgradePortraitResolution(raw)
    }

    private fun upgradePortraitResolution(url: String): String {
        if (url.isBlank()) return ""
        return url.trim()
            .replace("http://", "https://")
            .replace("-150x150", "-500x500")
            .replace("_150x150", "_500x500")
            .replace("-50x50", "-500x500")
            .replace("_50x50", "_500x500")
            .replace("150x150", "500x500")
            .replace("50x50", "500x500")
            .replace("/250x250-", "/1000x1000-")
            .replace("/500x500-", "/1000x1000-")
    }

    private fun normalizeArtistToken(name: String): String {
        return name.lowercase()
            .replace("&", " ")
            .replace(" and ", " ")
            .replace(".", "")
            .replace("-", " ")
            .replace(Regex("\\(.*?\\)"), "")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun isGenericCompilationAlbum(albumName: String): Boolean {
        val a = albumName.lowercase().trim()
        val spamTokens = listOf(
            "best of", "all time", "world music", "greatest", "collection",
            "top 10", "top 20", "top 25", "top 50", "top 100", "jukebox", "evergreen",
            "superhit", "non stop", "non-stop", "valentine", "monsoon", "sadabahar",
            "hits of", "ultimate love", "special", "india tour", "tour hits",
            "unwind", "rewind", "essentials", "tribute", "most played", "chartbuster"
        )
        return spamTokens.any { a.contains(it) } || a.endsWith(" hits") || a.contains(" hits ")
    }

    internal fun albumAuthenticityScore(song: SongEntity, query: String = ""): Int {
        var score = 0
        val album = song.album.lowercase()
        val title = song.title.lowercase()
        val q = query.lowercase().trim()
        val wantsRemixOrLofi = q.contains("lofi") || q.contains("lo-fi") ||
            q.contains("remix") || q.contains("slowed") || q.contains("mashup") ||
            q.contains("reverb") || q.contains("instrumental") || q.contains("flute") || q.contains("unplugged")

        if (isGenericCompilationAlbum(album)) score -= 75 else score += 40
        if (!wantsRemixOrLofi && (title.contains("lofi") || title.contains("lo-fi") || title.contains("slowed") ||
                title.contains("reverb") || title.contains("mashup") ||
                title.contains("karaoke") || title.contains("instrumental") ||
                title.contains("flute") || title.contains("unplugged"))) {
            score -= 55
        }
        val fromMatch = Regex("\\(from\\s*[\"“']([^\"”')]+)").find(title)
        if (fromMatch != null) {
            val filmName = fromMatch.groupValues[1].trim()
            if (filmName.length >= 3) {
                if (album.contains(filmName)) score += 65 else score -= 65
            }
        }
        if (album.contains("original motion picture") ||
            album.equals(song.title, ignoreCase = true) ||
            (album.isNotBlank() && song.title.contains(song.album, ignoreCase = true))) {
            score += 24
        }
        if (song.artworkUri.contains("500x500") || song.artworkUri.contains("1000x1000")) score += 10
        if (song.playCount > 100) score += 15
        if (q.isNotBlank()) {
            val cleanTitleKey = normSongDedupKey(title)
            val cleanQKey = normSongDedupKey(q)
            if (cleanQKey.isNotEmpty() && cleanTitleKey == cleanQKey) score += 120
            else if (title.contains(q)) score += 80
            if (song.artist.lowercase().contains(q) || album == q) score += 75
            else if (album.isNotBlank() && album.contains(q)) score += 55
            val hay = "$title ${song.artist.lowercase()} $album"
            val matchedWords = q.split(Regex("\\s+")).count { it.length >= 2 && hay.contains(it) }
            score += matchedWords * 12
        }
        return score
    }

    private fun normSongDedupKey(title: String): String {
        return title.lowercase()
            .substringBefore("(from")
            .substringBefore("[from")
            .substringBefore(" - from")
            .replace(Regex("[^\\p{L}\\p{N}]"), "")
            .trim()
    }

    fun decryptMediaUrl(encryptedUrl: String, preferredBitrate: String = "320"): String {
        if (encryptedUrl.isBlank()) return ""
        return try {
            val keyBytes = DES_KEY.toByteArray(Charsets.UTF_8)
            val keySpec = SecretKeySpec(keyBytes, "DES")
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            val decoded = try {
                java.util.Base64.getDecoder().decode(encryptedUrl.trim())
            } catch (t: Throwable) {
                android.util.Base64.decode(encryptedUrl.trim(), android.util.Base64.DEFAULT)
            }
            val decrypted = cipher.doFinal(decoded)
            val rawUrl = String(decrypted, Charsets.UTF_8)
            val targetSuffix = when (preferredBitrate) {
                "96", "low", "datasaver" -> "_96.mp4"
                "160", "standard" -> "_160.mp4"
                else -> "_320.mp4"
            }
            rawUrl.replace("_96.mp4", targetSuffix)
                .replace("_160.mp4", targetSuffix)
                .replace("_320.mp4", targetSuffix)
                .replace("http://", "https://")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decrypt media url", e)
            ""
        }
    }

    private fun cleanHtml(text: String): String {
        return text.replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#039;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()
    }

    private fun parseCleanJsonObject(raw: String): JSONObject? {
        if (raw.isBlank()) return null
        val startIdx = raw.indexOf('{')
        if (startIdx < 0) return null
        val trimmed = if (startIdx == 0) raw else raw.substring(startIdx)
        return try {
            JSONObject(trimmed)
        } catch (e: Exception) {
            null
        }
    }

    private fun parseCleanJsonArray(raw: String): JSONArray? {
        if (raw.isBlank()) return null
        val startIdx = raw.indexOf('[')
        if (startIdx < 0) return null
        val trimmed = if (startIdx == 0) raw else raw.substring(startIdx)
        return try {
            JSONArray(trimmed)
        } catch (e: Exception) {
            null
        }
    }

    private fun normalizeMediaUrl(rawUrl: String, preferredBitrate: String = "320"): String {
        if (rawUrl.isBlank()) return ""
        val targetSuffix = when (preferredBitrate) {
            "96", "low", "datasaver" -> "_96.mp4"
            "160", "standard" -> "_160.mp4"
            else -> "_320.mp4"
        }
        return rawUrl.trim()
            .replace("preview.saavncdn.com", "aac.saavncdn.com")
            .replace("_12_p.mp4", targetSuffix)
            .replace("_48_p.mp4", targetSuffix)
            .replace("_96_p.mp4", targetSuffix)
            .replace("_160_p.mp4", targetSuffix)
            .replace("_320_p.mp4", targetSuffix)
            .replace("_12.mp4", targetSuffix)
            .replace("_48.mp4", targetSuffix)
            .replace("_96.mp4", targetSuffix)
            .replace("_160.mp4", targetSuffix)
            .replace("_320.mp4", targetSuffix)
            .replace("http://", "https://")
    }

    suspend fun searchSongs(query: String, limit: Int = 80, page: Int = 1): List<SongEntity> = withContext(Dispatchers.IO) {
        val rawQ = query.trim()
        if (rawQ.isBlank()) return@withContext emptyList()
        val cleanQ = if (rawQ.any { it in '\u0900'..'\u097F' }) {
            com.example.core.search.SwarixElasticVectorSearchEngine.transliterateDevanagariToRoman(rawQ).ifBlank { rawQ }
        } else {
            rawQ
        }

        val cacheKey = "${cleanQ.lowercase()}_${limit}_$page"
        searchCache[cacheKey]?.let { cached ->
            if ((System.currentTimeMillis() - cached.timestampMs) < CACHE_TTL_MS && cached.songs.isNotEmpty()) {
                return@withContext cached.songs
            }
        }

        val combined = mutableListOf<SongEntity>()
        val bestByTitleKey = LinkedHashMap<String, SongEntity>()

        fun addUnique(list: List<SongEntity>) {
            for (s in list) {
                val tKey = normSongDedupKey(s.title)
                val key = if (tKey.isNotBlank()) "$tKey|${s.artist.lowercase().split(",", "&").firstOrNull()?.trim().orEmpty().take(12)}" else s.id
                val existing = bestByTitleKey[key]
                if (existing == null || albumAuthenticityScore(s, cleanQ) > albumAuthenticityScore(existing, cleanQ)) {
                    bestByTitleKey[key] = s
                }
            }
        }

        val curatedExtra = curatedExpandedQueries(rawQ)

        coroutineScope {
            val primaryP1Deferred = async { fetchPrimaryResults(cleanQ, cleanQ, minOf(limit, 50), page) }
            val page2Deferred = if (limit > 25 && page == 1) {
                async { fetchPrimaryResults(cleanQ, cleanQ, 40, 2) }
            } else null
            val albumDeferred = if (page == 1) {
                async { fetchAlbumMatchingTracks(cleanQ) }
            } else null
            val audiusDeferred = if (page == 1) {
                async { fetchAudiusTracks(cleanQ, limit = 12) }
            } else null
            val soundCloudDeferred = if (page == 1) {
                async { fetchSoundCloudTracks(curatedExtra.third.firstOrNull() ?: cleanQ, limit = 6) }
            } else null
            val curatedDeferred = if (page == 1 && curatedExtra.first.isNotEmpty()) {
                async {
                    curatedExtra.first.take(4).flatMap { sq ->
                        fetchPrimaryResults(sq, cleanQ, 12, 1)
                    }
                }
            } else null

            addUnique(primaryP1Deferred.await())
            page2Deferred?.await()?.let { addUnique(it) }
            albumDeferred?.await()?.let { addUnique(it) }
            curatedDeferred?.await()?.let { addUnique(it) }

            // Apple/iTunes bridge fallback when direct JioSaavn search yields few tracks
            if (bestByTitleKey.size < 18 && page == 1) {
                val itunesGlobalDeferred = async {
                    val usHits = fetchItunesSearchSongs(cleanQ, country = "US", limit = 10)
                    val inHits = fetchItunesSearchSongs(cleanQ, country = "IN", limit = 10)
                    (inHits + usHits)
                        .distinctBy { it.title.lowercase() }
                        .take(12)
                        .map { track -> async { resolveSingleItunesTrackToJioSaavn(track) } }
                        .awaitAll()
                        .filter { !it.id.startsWith("itunes_") && !it.contentUri.contains("audio-ssl.itunes.apple.com") }
                }
                addUnique(itunesGlobalDeferred.await())
            }

            // Include full-length SoundCloud tracks (>90s AAC HLS) & Audius tracks
            soundCloudDeferred?.await()?.let { scList ->
                if (scList.isNotEmpty()) addUnique(scList)
            }
            audiusDeferred?.await()?.let { audiusList ->
                if (bestByTitleKey.size < limit) {
                    addUnique(audiusList)
                }
            }
        }

        combined.addAll(
            bestByTitleKey.values.sortedByDescending { albumAuthenticityScore(it, cleanQ) }
        )

        if (combined.isNotEmpty()) {
            if (searchCache.size > 80) searchCache.clear()
            searchCache[cacheKey] = CachedSearch(combined, System.currentTimeMillis())
        }
        combined.take(limit)
    }

    private fun fetchPrimaryResults(rawQuery: String, contextQuery: String, limit: Int, page: Int): List<SongEntity> {
        val songs = mutableListOf<SongEntity>()
        try {
            val encodedQuery = URLEncoder.encode(rawQuery, "UTF-8")
            val url = "$BASE_URL?__call=search.getResults&q=$encodedQuery&_format=json&_marker=0&api_version=4&ctx=android&n=$limit&p=$page"
            val request = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 Chrome/120.0.0.0 Mobile Safari/537.36")
                .addHeader("Accept", "application/json, text/plain, */*")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val json = parseCleanJsonObject(body) ?: return emptyList()
                val results = json.optJSONArray("results") ?: return emptyList()

                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val entity = parsePrimarySongItem(item, contextQuery, i)
                    if (entity != null) songs.add(entity)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Primary JioSaavn search failed for '$rawQuery' (p=$page): ${e.message}")
        }
        return songs
    }

    private fun parsePrimarySongItem(item: JSONObject, contextQuery: String, index: Int): SongEntity? {
        val id = item.optString("id", "").trim()
        if (id.isBlank()) return null
        val title = cleanHtml(item.optString("title", item.optString("song", "Unknown Track")))
        val rawImage = item.optString("image", "")
        val hdImage = rawImage.replace("150x150", "500x500").replace("50x50", "500x500")

        val moreInfo = item.optJSONObject("more_info")
        val supports320 = !moreInfo?.optString("320kbps", "").equals("false", ignoreCase = true)
        val bitratePref = if (supports320) "320" else "160"
        val encUrl = moreInfo?.optString("encrypted_media_url", "").orEmpty()
            .ifBlank { item.optString("encrypted_media_url", "") }
        val audioUrl = decryptMediaUrl(encUrl, bitratePref)
        if (audioUrl.isBlank()) return null

        val singers = if (moreInfo != null) extractPrimaryArtists(moreInfo) else ""
        val musicArtist = moreInfo?.optString("music", "").orEmpty()
        val primaryArtistsField = item.optString("primary_artists", "")
        val subtitle = item.optString("subtitle", "")
        val artist = cleanHtml(
            when {
                singers.isNotBlank() -> singers
                primaryArtistsField.isNotBlank() -> primaryArtistsField
                musicArtist.isNotBlank() -> musicArtist
                subtitle.isNotBlank() -> subtitle
                else -> "Various Artists"
            }
        )
        val album = cleanHtml(moreInfo?.optString("album", "").orEmpty().ifBlank { item.optString("album", "Swarix Music") })
        val durationSec = (moreInfo?.optString("duration", "")?.toLongOrNull())
            ?: (item.optString("duration", "")?.toLongOrNull()) ?: 0L
        // Reject ringtone / 30s-59s snippets and teasers
        val lowerTitleCheck = title.lowercase()
        if (durationSec in 1L..59L) return null
        if (lowerTitleCheck.contains("ringtone") || lowerTitleCheck.contains("teaser") ||
            lowerTitleCheck.contains("promo") || lowerTitleCheck.contains("snippet")) return null
        val durationMs = durationSec * 1000L

        val rawPlays = item.optString("play_count", "").toLongOrNull()
            ?: moreInfo?.optString("play_count", "")?.toLongOrNull() ?: 0L
        val scaledPopularity = (rawPlays / 10_000L).toInt().coerceIn(0, 50_000)

        val apiLanguage = normalizeApiLanguage(
            item.optString("language", "").ifBlank { moreInfo?.optString("language", "").orEmpty() }
        )
        val year = item.optString("year", "").toIntOrNull()
            ?: moreInfo?.optString("release_date", "")?.take(4)?.toIntOrNull()
        val label = cleanHtml(moreInfo?.optString("label", "").orEmpty())
        val inferredGenre = inferGenreFromQueryAndLang(contextQuery, apiLanguage, label)
        val inferredMood = inferMoodFromQuery(contextQuery)

        return SongEntity(
            id = "online_$id",
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            contentUri = audioUrl,
            artworkUri = hdImage,
            genre = inferredGenre,
            mood = inferredMood,
            lyrics = "Streaming track: $title by $artist ($album)",
            isFavorite = false,
            playCount = scaledPopularity,
            dateAdded = System.currentTimeMillis() - (index * 1000L),
            isLocal = false,
            language = apiLanguage,
            subgenre = inferredGenre,
            releaseYear = year,
            isAvailable = audioUrl.isNotBlank()
        )
    }

    private fun fetchAudiusTracks(query: String, limit: Int = 15): List<SongEntity> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "$AUDIUS_API_BASE/tracks/search?query=$encoded&app_name=swarix"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", CHROME_UA)
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parseAudiusTrackList(resp.body?.string().orEmpty(), query, limit)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audius search failed for '$query': ${e.message}")
            emptyList()
        }
    }

    private fun fetchAudiusTrending(limit: Int = 15): List<SongEntity> {
        return try {
            val url = "$AUDIUS_API_BASE/tracks/trending?time=week&app_name=swarix"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", CHROME_UA)
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                parseAudiusTrackList(resp.body?.string().orEmpty(), "Global Trending", limit)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audius trending failed: ${e.message}")
            emptyList()
        }
    }

    private fun parseAudiusTrackList(body: String, contextQuery: String, limit: Int): List<SongEntity> {
        val songs = mutableListOf<SongEntity>()
        val json = parseCleanJsonObject(body) ?: return emptyList()
        val data = json.optJSONArray("data") ?: return emptyList()
        for (i in 0 until minOf(data.length(), limit)) {
            val item = data.optJSONObject(i) ?: continue
            val id = item.optString("id", "").trim()
            val title = cleanHtml(item.optString("title", ""))
            val durSec = item.optLong("duration", 0L)
            if (id.isBlank() || title.isBlank() || durSec in 1L..59L) continue
            val artist = cleanHtml(item.optJSONObject("user")?.optString("name", "").orEmpty())
                .ifBlank { "Independent Artist" }
            val artObj = item.optJSONObject("artwork")
            val artUrl = artObj?.optString("480x480", "")
                .orEmpty()
                .ifBlank { artObj?.optString("1000x1000", "").orEmpty() }
                .ifBlank { artObj?.optString("150x150", "").orEmpty() }
            val genre = cleanHtml(item.optString("genre", "Global Pop")).ifBlank { "Global Pop" }
            val mood = cleanHtml(item.optString("mood", "")).ifBlank { inferMoodFromQuery(contextQuery) }
            val year = item.optString("release_date", "").take(4).toIntOrNull()
            val plays = (item.optLong("play_count", 0L) / 1000L).toInt().coerceIn(0, 50_000)

            songs.add(
                SongEntity(
                    id = "audius_$id",
                    title = title,
                    artist = artist,
                    album = cleanHtml(item.optString("description", "").take(48)).ifBlank { "Audius Global" },
                    durationMs = durSec * 1000L,
                    contentUri = "$AUDIUS_API_BASE/tracks/$id/stream?app_name=swarix",
                    artworkUri = artUrl,
                    genre = genre,
                    mood = mood,
                    lyrics = "Global track: $title by $artist",
                    isFavorite = false,
                    playCount = plays,
                    dateAdded = System.currentTimeMillis() - (i * 1000L),
                    isLocal = false,
                    language = "English",
                    subgenre = genre,
                    releaseYear = year,
                    isAvailable = true
                )
            )
        }
        return songs
    }

    private fun fetchItunesSearchSongs(query: String, country: String = "US", limit: Int = 15): List<SongEntity> {
        val songs = mutableListOf<SongEntity>()
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encoded&country=$country&entity=song&limit=$limit"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", CHROME_UA)
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val results = json.optJSONArray("results") ?: return emptyList()
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val trackId = item.optLong("trackId", 0L)
                    val title = cleanHtml(item.optString("trackName", ""))
                    val credit = cleanHtml(item.optString("artistName", ""))
                    val previewUrl = item.optString("previewUrl", "").trim()
                    if (trackId == 0L || title.isBlank() || credit.isBlank() || previewUrl.isBlank()) continue
                    val album = cleanHtml(item.optString("collectionName", "Single"))
                    val art = item.optString("artworkUrl100", "").replace("100x100", "500x500")
                    val durMs = item.optLong("trackTimeMillis", 210_000L).coerceAtLeast(30_000L)
                    val year = item.optString("releaseDate", "").take(4).toIntOrNull()
                    val genre = cleanHtml(item.optString("primaryGenreName", "Pop")).ifBlank { "Pop" }
                    songs.add(
                        SongEntity(
                            id = "itunes_$trackId",
                            title = title,
                            artist = credit,
                            album = album,
                            durationMs = durMs,
                            contentUri = previewUrl,
                            artworkUri = art,
                            genre = genre,
                            mood = inferMoodFromQuery(query),
                            lyrics = "Verified catalog track: $title by $credit ($album)",
                            isFavorite = false,
                            playCount = 0,
                            dateAdded = System.currentTimeMillis() - (i * 1000L),
                            isLocal = false,
                            language = if (country == "IN") "Hindi" else "English",
                            subgenre = genre,
                            releaseYear = year,
                            isAvailable = true
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "iTunes song search failed ($country) for '$query': ${e.message}")
        }
        return songs
    }

    private fun curatedExpandedQueries(rawQuery: String): Triple<List<String>, List<String>, List<String>> {
        val roman = if (rawQuery.any { it in '\u0900'..'\u097F' }) {
            com.example.core.search.SwarixElasticVectorSearchEngine.transliterateDevanagariToRoman(rawQuery)
        } else {
            rawQuery
        }
        val q = "$rawQuery $roman".lowercase()
        val songs = mutableListOf<String>()
        val movies = mutableListOf<String>()
        val sc = mutableListOf<String>()

        if (q.contains("yadon se duri") || q.contains("yaadon se doori") ||
            q.contains("duri behtar") || q.contains("doori behtar") ||
            q.contains("teri yadon se") || q.contains("teri yaadon se")
        ) {
            songs += listOf("Teri Yaadon Se Doori Behtar Hai", "Blood Money")
            sc += listOf("Teri Yaadon Se Blood Money", "Teri Yaadon Se Mustafa Zahid")
            movies += "Blood Money"
        }
        if (q.contains("jo tere sang") || q.contains("sang kate") || q.contains("sang kaate") || q.contains("kate raten")) {
            songs += listOf("Jo Tere Sang Kaati Raatein", "Blood Money")
            sc += listOf("Jo Tere Sang Blood Money", "Jo Tere Sang Mustafa Zahid")
            movies += "Blood Money"
        }
        if (q.contains("blood money") || q.contains("kunal khemu") || q.contains("kunal kemmu") || q.contains("amrita puri")) {
            songs += listOf("Chaahat Blood Money", "Gunaah Unplugged Blood Money", "Arzoo Blood Money", "Jiya Dhadak Kalyug", "Kinna Sona Bhaag Johnny")
            sc += listOf("Teri Yaadon Se Blood Money", "Jo Tere Sang Blood Money", "Gunaah Blood Money Mustafa Zahid")
            movies += listOf("Blood Money", "Kalyug", "Bhaag Johnny")
        }
        if (q.contains("pranay") || q.contains("rijia")) {
            songs += listOf("Maine Khud Ko Ragini MMS 2", "Get Ready To Fight", "Tere Bina Main Hu Hi Nahi")
            sc += listOf("Teri Yaadon Se Mustafa Zahid Pranay M Rijia")
            movies += listOf("Blood Money", "Ragini MMS 2")
        }
        if (q.contains("mustafa zahid")) {
            songs += listOf("Toh Phir Aao Awarapan", "Tera Mera Rishta Awarapan", "Maine Khud Ko Ragini MMS 2", "Gunaah Blood Money")
            sc += listOf("Teri Yaadon Se Blood Money", "Jo Tere Sang Blood Money", "Hum Jee Lenge Murder 3", "Bhula Dena Mustafa Zahid")
            movies += listOf("Blood Money", "Awarapan", "Murder 3")
        }
        if (q.contains("horror") || q.contains("bhoot") || q.contains("ghost") ||
            q.contains("daraw") || q.contains("haunted") || q.contains("vikram bhatt") || q.contains("vishesh")
        ) {
            movies += listOf(
                "Raaz", "Raaz Reboot", "Raaz 3", "1920", "1920 Evil Returns",
                "1920 London", "1921", "Haunted", "Creature 3D", "Murder 2",
                "Murder 3", "Alone", "Ek Thi Daayan", "Ragini MMS 2", "Khamoshiyan",
                "Jannat 2", "Hate Story 2", "Hate Story 3", "Stree 2", "Bhool Bhulaiyaa 2", "Munjya"
            )
            songs += listOf("Lo Maan Liya Raaz Reboot", "Apnaa Mujhe Tu Lagaa 1920", "Uska Hi Banana 1920", "Hale Dil Murder 2", "Tum Ho Mera Pyar Haunted")
        }
        if (q.contains("romantic") || q.contains("love") || q.contains("pyar") || q.contains("ishq")) {
            movies += listOf("Aashiqui 2", "Blood Money", "Awarapan", "1920 Evil Returns", "Ek Villain", "Kabir Singh")
            songs += listOf("Arijit Singh Romantic", "Atif Aslam Romantic", "Mustafa Zahid", "Mithoon")
        }
        if (q.contains("punjabi")) {
            movies += listOf("Punjabi Top 50", "Making Memories Karan Aujla", "Moosetape Sidhu Moose Wala", "Saroor Arjan Dhillon")
            songs += listOf("Karan Aujla", "Sidhu Moose Wala", "Diljit Dosanjh", "Arjan Dhillon", "Babbu Maan", "Hustinder", "Shubh", "Talwiinder")
        }
        return Triple(songs.distinct(), movies.distinct(), sc.distinct())
    }

    private fun resolveSoundCloudClientId(): String {
        val now = System.currentTimeMillis()
        if (scClientId.isNotBlank() && (now - scClientTsMs) < 6 * 3600_000L) return scClientId
        return try {
            val htmlReq = Request.Builder()
                .url("https://soundcloud.com/search?q=music")
                .addHeader("User-Agent", CHROME_UA)
                .build()
            val html = client.newCall(htmlReq).execute().use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
            val jsMatches = Regex("https://a-v2\\.sndcdn\\.com/assets/[0-9a-zA-Z\\-]+\\.js").findAll(html).toList()
            val cidRe = Regex("client_id:\"([a-zA-Z0-9]{32})\"")
            for (m in jsMatches.takeLast(3).reversed()) {
                val jsBody = client.newCall(Request.Builder().url(m.value).build()).execute().use {
                    if (it.isSuccessful) it.body?.string().orEmpty() else ""
                }
                val found = cidRe.find(jsBody)?.groupValues?.getOrNull(1).orEmpty()
                if (found.isNotBlank()) {
                    scClientId = found
                    scClientTsMs = now
                    return found
                }
            }
            ""
        } catch (e: Exception) {
            Log.w(TAG, "SoundCloud client_id resolve failed: ${e.message}")
            ""
        }
    }

    private fun resolveSoundCloudPlayUrl(transcodingUrl: String): String {
        val clean = transcodingUrl.removePrefix("sc_transcode://").trim()
        if (clean.isBlank()) return ""
        val cid = resolveSoundCloudClientId()
        if (cid.isBlank()) return ""
        return try {
            val sep = if (clean.contains("?")) "&" else "?"
            val req = Request.Builder().url("$clean${sep}client_id=$cid").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return ""
                json.optString("url", "").trim()
            }
        } catch (e: Exception) {
            Log.w(TAG, "SoundCloud stream resolve failed: ${e.message}")
            ""
        }
    }

    private fun fetchSoundCloudTracks(query: String, limit: Int = 6): List<SongEntity> {
        val cid = resolveSoundCloudClientId()
        if (cid.isBlank()) return emptyList()
        val out = mutableListOf<SongEntity>()
        try {
            val enc = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://api-v2.soundcloud.com/search/tracks?q=$enc&client_id=$cid&limit=${maxOf(limit, 8)}")
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val col = json.optJSONArray("collection") ?: return emptyList()
                for (i in 0 until col.length()) {
                    val item = col.optJSONObject(i) ?: continue
                    val durMs = item.optLong("duration", 0L)
                    if (durMs < 90_000L) continue // Full songs only (>90s)
                    val id = item.optString("id", "").trim()
                    val title = cleanHtml(item.optString("title", ""))
                    if (id.isBlank() || title.isBlank()) continue
                    val user = item.optJSONObject("user")
                    val artist = cleanHtml(user?.optString("username", "").orEmpty()).ifBlank { "Artist" }
                    val transcodings = item.optJSONObject("media")?.optJSONArray("transcodings") ?: continue
                    var pickedUrl = ""
                    var progUrl = ""
                    var hlsMp4Url = ""
                    for (j in 0 until transcodings.length()) {
                        val tr = transcodings.optJSONObject(j) ?: continue
                        val tUrl = tr.optString("url", "")
                        val fmt = tr.optJSONObject("format")
                        val proto = fmt?.optString("protocol", "")
                        val mime = fmt?.optString("mime_type", "") ?: ""
                        if (proto == "progressive" && progUrl.isBlank()) progUrl = tUrl
                        if (proto == "hls" && mime.contains("mp4") && hlsMp4Url.isBlank()) hlsMp4Url = tUrl
                        if (pickedUrl.isBlank()) pickedUrl = tUrl
                    }
                    val bestTranscode = progUrl.ifBlank { hlsMp4Url.ifBlank { pickedUrl } }
                    if (bestTranscode.isBlank()) continue

                    val rawArt = item.optString("artwork_url", "")
                        .ifBlank { user?.optString("avatar_url", "").orEmpty() }
                        .replace("-large", "-t500x500")
                    val plays = (item.optLong("playback_count", 1000L) / 1000L).toInt().coerceIn(0, 50_000)

                    out.add(
                        SongEntity(
                            id = "sc_$id",
                            title = title,
                            artist = artist,
                            album = query,
                            durationMs = durMs,
                            contentUri = "sc_transcode://$bestTranscode",
                            artworkUri = rawArt,
                            genre = "Bollywood",
                            mood = inferMoodFromQuery(query),
                            lyrics = "Full stream: $title by $artist",
                            isFavorite = false,
                            playCount = plays,
                            dateAdded = System.currentTimeMillis() - (i * 1000L),
                            isLocal = false,
                            language = "Hindi",
                            subgenre = "Streaming",
                            releaseYear = null,
                            isAvailable = true
                        )
                    )
                    if (out.size >= limit) break
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "SoundCloud search failed for '$query': ${e.message}")
        }
        return out
    }

    suspend fun searchMovieAlbums(query: String, limit: Int = 8): List<RemoteArtistAlbum> = withContext(Dispatchers.IO) {
        val raw = query.trim()
        if (raw.isBlank()) return@withContext emptyList()
        val cleanQ = if (raw.any { it in '\u0900'..'\u097F' }) {
            com.example.core.search.SwarixElasticVectorSearchEngine.transliterateDevanagariToRoman(raw).ifBlank { raw }
        } else {
            raw
        }
        val extra = curatedExpandedQueries(raw)
        val targets = (listOf(cleanQ) + extra.second).distinct().take(6)
        val albums = mutableListOf<RemoteArtistAlbum>()
        val seenIds = mutableSetOf<String>()

        for (t in targets) {
            try {
                val enc = URLEncoder.encode(t, "UTF-8")
                val url = "$BASE_URL?__call=search.getAlbumResults&q=$enc&_format=json&_marker=0&api_version=4&ctx=android&n=5&p=1"
                client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return@use
                    val results = json.optJSONArray("results") ?: return@use
                    for (i in 0 until minOf(results.length(), 4)) {
                        val aObj = results.optJSONObject(i) ?: continue
                        val aid = aObj.optString("id", "").trim()
                        val aTitle = cleanHtml(aObj.optString("title", ""))
                        if (aid.isBlank() || aTitle.isBlank() || !seenIds.add(aid)) continue
                        if (isGenericCompilationAlbum(aTitle) && albums.isNotEmpty()) continue
                        val aArt = upgradePortraitResolution(aObj.optString("image", ""))
                        val tracks = if (albums.size < 3) fetchAlbumDetailsPublic(aid, aTitle) else emptyList()
                        albums.add(RemoteArtistAlbum(aid, aTitle, aArt, tracks))
                        if (albums.size >= limit) break
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Movie album search failed for '$t': ${e.message}")
            }
            if (albums.size >= limit) break
        }
        albums
    }

    fun fetchAlbumDetailsPublic(albumId: String, contextQuery: String): List<SongEntity> {
        val base = fetchAlbumDetailsById(albumId, contextQuery).toMutableList()
        if (contextQuery.isNotBlank() && base.size < 5) {
            val extraJio = fetchPrimaryResults(contextQuery, contextQuery, 15, 1)
                .filter { it.album.contains(contextQuery, ignoreCase = true) || it.title.contains(contextQuery, ignoreCase = true) }
            val extraSc = if (base.size <= 3 || contextQuery.contains("blood money", ignoreCase = true) || contextQuery.contains("awarapan", ignoreCase = true)) {
                fetchSoundCloudTracks("$contextQuery full song", limit = 6)
            } else emptyList()
            val seen = base.map { normSongDedupKey(it.title) }.toMutableSet()
            for (cand in (extraJio + extraSc)) {
                val k = normSongDedupKey(cand.title)
                if (k.isNotBlank() && seen.add(k)) base.add(cand)
            }
        }
        return base
    }

    private fun fetchAlbumMatchingTracks(query: String): List<SongEntity> {
        val tracks = mutableListOf<SongEntity>()
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val albumSearchUrl = "$BASE_URL?__call=search.getAlbumResults&q=$encoded&_format=json&_marker=0&api_version=4&ctx=android&n=4&p=1"
            val req = Request.Builder().url(albumSearchUrl).build()
            val albumIds = mutableListOf<String>()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val results = json.optJSONArray("results") ?: return emptyList()
                for (i in 0 until minOf(results.length(), 3)) {
                    val albumId = results.optJSONObject(i)?.optString("id", "").orEmpty()
                    if (albumId.isNotBlank()) albumIds.add(albumId)
                }
            }
            for (albumId in albumIds) {
                tracks.addAll(fetchAlbumDetailsById(albumId, query))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Album fallback search failed for '$query': ${e.message}")
        }
        return tracks
    }

    /**
     * Fetches a singer's complete catalog across JioSaavn Artist Discography,
     * JioSaavn Public Playlists, and iTunes IN Discography + full-length stream bridging
     * (ensuring even masked/delisted artists like Atif Aslam & Rahat Fateh Ali Khan resolve every hit, album, and playlist).
     */
    suspend fun searchArtistCompleteCatalog(
        artistName: String,
        maxSongs: Int = 100
    ): ArtistCompleteCatalog = withContext(Dispatchers.IO) {
        val cleanName = artistName.trim()
        if (cleanName.isBlank()) {
            return@withContext ArtistCompleteCatalog("", "", emptyList(), emptyList(), emptyList())
        }
        val cacheKey = cleanName.lowercase()
        artistCatalogCache[cacheKey]?.let { cached ->
            if ((System.currentTimeMillis() - cached.timestampMs) < ARTIST_CACHE_TTL_MS && cached.catalog.songs.isNotEmpty()) {
                return@withContext cached.catalog
            }
        }

        val bestSongsByTitle = LinkedHashMap<String, SongEntity>()
        val albumsList = mutableListOf<RemoteArtistAlbum>()
        val playlistsList = mutableListOf<RemoteArtistPlaylist>()
        var artistArtwork = ""

        fun normTitleKey(t: String): String = normSongDedupKey(t)

        fun matchesArtistCredit(credit: String, target: String): Boolean {
            if (credit.contains(target, ignoreCase = true)) return true
            val normTarget = normalizeArtistToken(target)
            if (normTarget.isNotBlank() && normalizeArtistToken(credit).contains(normTarget)) return true
            val tokens = normTarget.split(" ").filter { it.length >= 2 }
            return tokens.isNotEmpty() && tokens.all { normalizeArtistToken(credit).contains(it) }
        }

        fun addSongUnique(song: SongEntity) {
            val tl = song.title.lowercase()
            if (cleanName.equals("Mustafa Zahid", ignoreCase = true) &&
                (tl.contains("mustafa mustafa") ||
                    (song.language.equals("tamil", ignoreCase = true) && !matchesArtistCredit(song.artist, "Mustafa Zahid")))
            ) {
                return
            }
            val tKey = normTitleKey(song.title)
            val key = tKey.ifBlank { song.id }
            val existing = bestSongsByTitle[key]
            if (existing == null || albumAuthenticityScore(song, cleanName) > albumAuthenticityScore(existing, cleanName)) {
                bestSongsByTitle[key] = song
            }
        }

        val curated = curatedExpandedQueries(cleanName)

        coroutineScope {
            val jioArtistDeferred = async { findBestJioSaavnArtist(cleanName) }
            val iTunesTracksDeferred = async { fetchItunesArtistTracks(cleanName, limit = 80) }
            val iTunesAlbumsDeferred = async { fetchItunesArtistAlbums(cleanName, limit = 25) }
            val publicPlaylistsDeferred = async { fetchArtistPublicPlaylists(cleanName) }
            val curatedDeferred = async {
                val extraSongs = curated.first.take(6).map { sq -> async { fetchPrimaryResults(sq, sq, 12, 1) } }.awaitAll().flatten()
                val scExtra = curated.third.take(4).map { scq -> async { fetchSoundCloudTracks(scq, limit = 6) } }.awaitAll().flatten()
                val movieAlbums = curated.second.take(3).map { mv -> async { searchMovieAlbums(mv, limit = 2) } }.awaitAll().flatten()
                Triple(extraSongs, scExtra, movieAlbums)
            }
            val directP1Deferred = async {
                fetchPrimaryResults(cleanName, cleanName, 40, 1)
                    .filter { matchesArtistCredit(it.artist, cleanName) }
            }
            val directP2Deferred = async {
                fetchPrimaryResults(cleanName, cleanName, 40, 2)
                    .filter { matchesArtistCredit(it.artist, cleanName) }
            }
            val directP3Deferred = async {
                fetchPrimaryResults(cleanName, cleanName, 40, 3)
                    .filter { matchesArtistCredit(it.artist, cleanName) }
            }

            val bestArtist = jioArtistDeferred.await()
            if (bestArtist != null) {
                artistArtwork = bestArtist.second
                val pageDetails = fetchJioSaavnArtistPageDetails(bestArtist.first, cleanName, page = 0)
                if (pageDetails.artworkUri.contains("/artists/") && !pageDetails.artworkUri.contains("artist-default")) {
                    artistArtwork = pageDetails.artworkUri
                }
                pageDetails.songs.forEach { addSongUnique(it) }
                albumsList.addAll(pageDetails.albums)
                pageDetails.albums.flatMap { it.tracks }.forEach { addSongUnique(it) }
                playlistsList.addAll(pageDetails.playlists)
                pageDetails.playlists.flatMap { it.tracks }.forEach { addSongUnique(it) }
            }

            directP1Deferred.await().forEach { addSongUnique(it) }
            directP2Deferred.await().forEach { addSongUnique(it) }
            directP3Deferred.await().forEach { addSongUnique(it) }

            val publicPlaylists = publicPlaylistsDeferred.await()
            playlistsList.addAll(publicPlaylists)
            publicPlaylists.flatMap { it.tracks }.forEach { addSongUnique(it) }

            val (extraCuratedSongs, extraScSongs, extraMovieAlbums) = curatedDeferred.await()
            extraCuratedSongs.forEach { addSongUnique(it) }
            extraScSongs.forEach { addSongUnique(it) }
            for (ma in extraMovieAlbums) {
                if (albumsList.none { it.title.equals(ma.title, ignoreCase = true) }) {
                    albumsList.add(ma)
                }
                ma.tracks.forEach { addSongUnique(it) }
            }

            // Bridge iTunes verified tracks (handles masked Indian artists & Global Spotify/Apple stars)
            val iTunesTracks = iTunesTracksDeferred.await()
            val unresolvedForBridge = iTunesTracks.filter { track ->
                val tKey = normTitleKey(track.title)
                tKey.isNotBlank() && !bestSongsByTitle.containsKey(tKey)
            }

            // Resolve full-length 320kbps JioSaavn / Audius streams in bounded batches;
            // NEVER serve raw 30-second iTunes previews pretending to be full songs.
            val bridgeTargets = unresolvedForBridge.take(24)
            for (chunk in bridgeTargets.chunked(6)) {
                val bridgedSongs = chunk.map { itunesSong ->
                    async { resolveSingleItunesTrackToJioSaavn(itunesSong) }
                }.awaitAll()
                bridgedSongs
                    .filter { !it.id.startsWith("itunes_") && !it.contentUri.contains("audio-ssl.itunes.apple.com") }
                    .forEach { addSongUnique(it) }
            }

            // Include iTunes albums if albums list is sparse
            val allSongsSnapshot = bestSongsByTitle.values.toList()
            val iTunesAlbums = iTunesAlbumsDeferred.await()
            for (ialb in iTunesAlbums) {
                if (albumsList.none { it.title.equals(ialb.title, ignoreCase = true) }) {
                    val matchingTracks = allSongsSnapshot.filter {
                        it.album.equals(ialb.title, ignoreCase = true) ||
                            it.album.contains(ialb.title, ignoreCase = true)
                    }
                    albumsList.add(ialb.copy(tracks = matchingTracks))
                }
            }
        }
        val allSongs = bestSongsByTitle.values.sortedByDescending { albumAuthenticityScore(it, cleanName) }

        // Build fallback curated artist playlists if public JioSaavn playlist search returned few/none
        if (playlistsList.isEmpty() && allSongs.isNotEmpty()) {
            val cover = allSongs.firstOrNull { it.artworkUri.isNotBlank() }?.artworkUri ?: artistArtwork
            playlistsList.add(
                RemoteArtistPlaylist(
                    id = "artist_pl_thisis_${cleanName.hashCode()}",
                    title = "This Is $cleanName",
                    description = "All-time hits, Bollywood & signature tracks by $cleanName",
                    coverUri = cover,
                    tracks = allSongs.take(40)
                )
            )
            if (allSongs.size > 15) {
                playlistsList.add(
                    RemoteArtistPlaylist(
                        id = "artist_pl_essentials_${cleanName.hashCode()}",
                        title = "$cleanName Essentials & Deep Cuts",
                        description = "Complete discography essentials, duets & albums by $cleanName",
                        coverUri = allSongs.getOrNull(1)?.artworkUri ?: cover,
                        tracks = allSongs.drop(10).take(40)
                    )
                )
            }
        }

        val finalArt = artistArtwork.ifBlank {
            allSongs.firstOrNull { it.artworkUri.isNotBlank() }?.artworkUri.orEmpty()
        }

        val catalog = ArtistCompleteCatalog(
            artistName = cleanName,
            artworkUri = finalArt,
            songs = allSongs.take(maxSongs),
            albums = albumsList.filter { it.title.isNotBlank() }.distinctBy { it.title.lowercase() },
            playlists = playlistsList.distinctBy { it.title.lowercase() }
        )

        if (catalog.songs.isNotEmpty()) {
            if (artistCatalogCache.size > 40) artistCatalogCache.clear()
            artistCatalogCache[cacheKey] = CachedArtistCatalog(catalog, System.currentTimeMillis())
        }
        catalog
    }

    /**
     * Upgrades an iTunes/Apple discovery track or stale stream URL to a verified full-length
     * JioSaavn / Audius stream on demand.
     */
    suspend fun resolvePlayableSong(song: com.example.core.model.Song): com.example.core.model.Song = withContext(Dispatchers.IO) {
        if (song.isLocal) return@withContext song
        if (song.id.startsWith("sc_") || song.contentUri.startsWith("sc_transcode://")) {
            val scUrl = if (song.contentUri.startsWith("sc_transcode://")) {
                resolveSoundCloudPlayUrl(song.contentUri)
            } else {
                song.contentUri
            }
            if (scUrl.isNotBlank()) {
                return@withContext song.copy(contentUri = scUrl, isAvailable = true)
            }
        }
        val needsUpgrade = song.id.startsWith("itunes_") ||
            song.contentUri.contains("audio-ssl.itunes.apple.com") ||
            song.contentUri.isBlank()
        val fakeEntity = SongEntity(
            id = song.id,
            title = song.title,
            artist = song.artist,
            album = song.album,
            durationMs = song.durationMs,
            contentUri = song.contentUri,
            artworkUri = song.artworkUri,
            genre = song.genre,
            mood = song.mood,
            lyrics = song.lyrics,
            isFavorite = song.isFavorite,
            playCount = song.playCount,
            dateAdded = song.dateAdded,
            isLocal = song.isLocal,
            language = song.language,
            subgenre = song.subgenre,
            releaseYear = song.releaseYear,
            isAvailable = song.isAvailable
        )
        val resolved = resolveSingleItunesTrackToJioSaavn(fakeEntity)
        if (resolved.contentUri.isNotBlank() &&
            resolved.isAvailable &&
            !resolved.contentUri.contains("audio-ssl.itunes.apple.com") &&
            !resolved.contentUri.contains("preview.saavncdn.com") &&
            (needsUpgrade || resolved.contentUri != song.contentUri)
        ) {
            song.copy(
                contentUri = resolved.contentUri,
                durationMs = maxOf(song.durationMs, resolved.durationMs),
                artworkUri = song.artworkUri.ifBlank { resolved.artworkUri },
                isAvailable = true
            )
        } else if (song.contentUri.contains("audio-ssl.itunes.apple.com") || song.contentUri.contains("preview.saavncdn.com")) {
            song.copy(contentUri = "", isAvailable = false)
        } else {
            song
        }
    }

    private fun resolveSingleItunesTrackToJioSaavn(itunesSong: SongEntity): SongEntity {
        val cleanTitle = itunesSong.title
            .substringBefore("(From")
            .substringBefore("[From")
            .substringBefore("(feat.")
            .substringBefore(" - ")
            .trim()
        val mainArtist = itunesSong.artist
            .split(",", "&", "feat.", "ft.", " x ")
            .firstOrNull()?.trim().orEmpty()
        val albumClean = itunesSong.album
            .substringBefore("(Original")
            .substringBefore(" - Single")
            .trim()
        val queryWithArtist = if (mainArtist.isNotBlank()) "$cleanTitle $mainArtist" else cleanTitle
        val queryWithAlbum = if (albumClean.isNotBlank() && !albumClean.equals(cleanTitle, ignoreCase = true)) {
            "$cleanTitle $albumClean"
        } else {
            queryWithArtist
        }

        val candidates = (
            fetchPrimaryResults(queryWithArtist, itunesSong.artist, 8, 1) +
                (if (queryWithAlbum != queryWithArtist) fetchPrimaryResults(queryWithAlbum, itunesSong.artist, 6, 1) else emptyList()) +
                fetchPrimaryResults(cleanTitle, itunesSong.artist, 8, 1)
            ).distinctBy { it.id }

        val normItunesTitle = cleanTitle.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}]"), "")
        val artistFirstWord = mainArtist.split(" ").firstOrNull().orEmpty()

        val filtered = candidates.filter { cand ->
            val ct = cand.title.lowercase()
            val normCand = normSongDedupKey(ct)
            val fullLengthOk = cand.durationMs <= 0L || cand.durationMs >= 60_000L
            val junkVersion = ct.contains("instrumental") || ct.contains("karaoke") ||
                ct.contains("mashup") || ct.contains("8d audio") || ct.contains("ringtone") ||
                ct.contains("slowed") || ct.contains("reverb") || ct.contains("lofi")
            val artistOk = artistFirstWord.isBlank() ||
                cand.artist.contains(artistFirstWord, ignoreCase = true) ||
                cand.artist.contains(mainArtist, ignoreCase = true) ||
                normCand == normItunesTitle
            fullLengthOk && !junkVersion && artistOk &&
                (normCand == normItunesTitle ||
                    (normItunesTitle.length >= 4 && normCand.startsWith(normItunesTitle) && normCand.length <= normItunesTitle.length + 14))
        }
        val match = filtered.maxByOrNull { cand ->
            var s = albumAuthenticityScore(cand, queryWithArtist)
            if (albumClean.isNotBlank() && cand.album.contains(albumClean, ignoreCase = true)) s += 35
            s
        }

        if (match != null && match.contentUri.isNotBlank() && !match.contentUri.contains("audio-ssl.itunes.apple.com")) {
            return match.copy(
                title = itunesSong.title.ifBlank { match.title },
                artist = itunesSong.artist.ifBlank { match.artist },
                album = itunesSong.album.ifBlank { match.album },
                durationMs = if (match.durationMs >= 60_000L) match.durationMs else itunesSong.durationMs,
                artworkUri = itunesSong.artworkUri.ifBlank { match.artworkUri },
                language = itunesSong.language.ifBlank { match.language },
                releaseYear = itunesSong.releaseYear ?: match.releaseYear
            )
        }

        // Secondary full-length fallbacks: SoundCloud AAC & Audius verified streaming catalog
        val scMatch = fetchSoundCloudTracks(queryWithArtist, limit = 4).firstOrNull { cand ->
            val normCand = cand.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
            cand.durationMs >= 90_000L && (normCand.contains(normItunesTitle) || normItunesTitle.length >= 4 && normCand.contains(normItunesTitle.take(6)))
        }
        if (scMatch != null) {
            val scStream = resolveSoundCloudPlayUrl(scMatch.contentUri)
            if (scStream.isNotBlank()) {
                return scMatch.copy(
                    contentUri = scStream,
                    title = itunesSong.title.ifBlank { scMatch.title },
                    artist = itunesSong.artist.ifBlank { scMatch.artist },
                    album = itunesSong.album.ifBlank { scMatch.album },
                    artworkUri = itunesSong.artworkUri.ifBlank { scMatch.artworkUri },
                    isAvailable = true
                )
            }
        }

        val audiusMatch = fetchAudiusTracks(queryWithArtist, limit = 6).firstOrNull { cand ->
            val normCand = cand.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
            cand.durationMs >= 60_000L && (normCand == normItunesTitle || (normItunesTitle.length >= 4 && normCand.contains(normItunesTitle)))
        }
        return if (audiusMatch != null && audiusMatch.contentUri.isNotBlank()) {
            audiusMatch.copy(
                title = itunesSong.title.ifBlank { audiusMatch.title },
                artist = itunesSong.artist.ifBlank { audiusMatch.artist },
                artworkUri = itunesSong.artworkUri.ifBlank { audiusMatch.artworkUri },
                language = itunesSong.language.ifBlank { audiusMatch.language },
                isAvailable = true
            )
        } else {
            // Never return a 30s Apple/Saavn preview URL as a fake playable full song
            itunesSong.copy(contentUri = "", isAvailable = false)
        }
    }

    private fun findBestJioSaavnArtist(artistName: String): Pair<String, String>? {
        return try {
            val encoded = URLEncoder.encode(artistName, "UTF-8")
            val url = "$BASE_URL?__call=search.getArtistResults&q=$encoded&_format=json&_marker=0&api_version=4&ctx=android&n=10&p=1"
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return null
                val results = json.optJSONArray("results") ?: return null
                val targetNorm = normalizeArtistToken(artistName)
                // Prefer exact solo artist match (ignoring punctuation like A.R. Rahman, Vishal-Shekhar)
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    val name = cleanHtml(obj.optString("name", ""))
                    val norm = normalizeArtistToken(name)
                    if (name.equals(artistName, ignoreCase = true) || (targetNorm.isNotBlank() && norm == targetNorm)) {
                        val id = obj.optString("id", "")
                        val img = upgradePortraitResolution(obj.optString("image", ""))
                        if (id.isNotBlank()) return id to img
                    }
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Artist ID lookup failed for '$artistName': ${e.message}")
            null
        }
    }

    private fun fetchJioSaavnArtistPageDetails(
        artistId: String,
        artistName: String,
        page: Int = 0
    ): ArtistCompleteCatalog {
        val songs = mutableListOf<SongEntity>()
        val albums = mutableListOf<RemoteArtistAlbum>()
        val playlists = mutableListOf<RemoteArtistPlaylist>()
        var artUri = ""
        try {
            val url = "$BASE_URL?__call=artist.getArtistPageDetails&artistId=$artistId&n_song=80&n_album=20&page=$page&_format=json&_marker=0&api_version=4&ctx=web6dot0"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", CHROME_UA)
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return ArtistCompleteCatalog(artistName, "", emptyList(), emptyList(), emptyList())
                }
                val json = parseCleanJsonObject(resp.body?.string().orEmpty())
                    ?: return ArtistCompleteCatalog(artistName, "", emptyList(), emptyList(), emptyList())
                artUri = upgradePortraitResolution(json.optString("image", ""))

                val topSongsArr = json.optJSONArray("topSongs")
                    ?: json.optJSONObject("topSongs")?.optJSONArray("songs")
                if (topSongsArr != null) {
                    for (i in 0 until topSongsArr.length()) {
                        val sObj = topSongsArr.optJSONObject(i) ?: continue
                        parsePrimarySongItem(sObj, artistName, i)?.let { songs.add(it) }
                    }
                }

                val albumsArr = json.optJSONArray("topAlbums")
                    ?: json.optJSONObject("topAlbums")?.optJSONArray("albums")
                if (albumsArr != null) {
                    for (i in 0 until minOf(albumsArr.length(), 8)) {
                        val aObj = albumsArr.optJSONObject(i) ?: continue
                        val aId = aObj.optString("id", "").trim()
                        val aTitle = cleanHtml(aObj.optString("title", ""))
                        if (aId.isBlank() || aTitle.isBlank()) continue
                        val aArt = upgradePortraitResolution(aObj.optString("image", ""))
                        val tracks = fetchAlbumDetailsById(aId, artistName)
                        albums.add(RemoteArtistAlbum(aId, aTitle, aArt, tracks))
                    }
                }

                val plArr = json.optJSONArray("dedicated_artist_playlist")
                    ?: json.optJSONArray("featured_artist_playlist")
                if (plArr != null) {
                    for (i in 0 until minOf(plArr.length(), 3)) {
                        val pObj = plArr.optJSONObject(i) ?: continue
                        val pid = pObj.optString("id", "").trim()
                        if (pid.isBlank()) continue
                        fetchPlaylistDetailsBundle(pid, artistName)?.let { playlists.add(it) }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Native artist page details failed for $artistId ($artistName): ${e.message}")
        }
        return ArtistCompleteCatalog(artistName, artUri, songs, albums, playlists)
    }

    private fun fetchPlaylistDetailsBundle(playlistId: String, contextQuery: String): RemoteArtistPlaylist? {
        return try {
            val detailUrl = "$BASE_URL?__call=playlist.getDetails&_format=json&_marker=0&api_version=4&ctx=android&listid=$playlistId"
            val req = Request.Builder()
                .url(detailUrl)
                .addHeader("User-Agent", CHROME_UA)
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return null
                val plTitle = cleanHtml(json.optString("title", contextQuery)).ifBlank { contextQuery }
                val plArt = upgradePortraitResolution(json.optString("image", ""))
                val listArr = json.optJSONArray("list") ?: return null
                val tracks = mutableListOf<SongEntity>()
                for (j in 0 until listArr.length()) {
                    val sItem = listArr.optJSONObject(j) ?: continue
                    parsePrimarySongItem(sItem, contextQuery, j)?.let { tracks.add(it) }
                }
                if (tracks.isEmpty()) return null
                RemoteArtistPlaylist(
                    id = "online_pl_$playlistId",
                    title = plTitle,
                    description = "Verified Chart Playlist • ${tracks.size} songs",
                    coverUri = plArt,
                    tracks = tracks
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Playlist detail failed for $playlistId: ${e.message}")
            null
        }
    }

    private fun fetchAlbumDetailsById(albumId: String, contextQuery: String): List<SongEntity> {
        val tracks = mutableListOf<SongEntity>()
        try {
            val detailUrl = "$BASE_URL?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=android&albumid=$albumId"
            val req = Request.Builder().url(detailUrl).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val listArr = json.optJSONArray("list") ?: return emptyList()
                for (i in 0 until listArr.length()) {
                    val sItem = listArr.optJSONObject(i) ?: continue
                    parsePrimarySongItem(sItem, contextQuery, i)?.let { tracks.add(it) }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Album detail failed for $albumId: ${e.message}")
        }
        return tracks
    }

    private fun fetchArtistPublicPlaylists(artistName: String): List<RemoteArtistPlaylist> {
        val playlists = mutableListOf<RemoteArtistPlaylist>()
        try {
            val encoded = URLEncoder.encode(artistName, "UTF-8")
            val url = "$BASE_URL?__call=search.getPlaylistResults&q=$encoded&_format=json&_marker=0&api_version=4&ctx=android&n=6&p=1"
            val req = Request.Builder().url(url).build()
            val candidateIds = mutableListOf<String>()
            val tokens = artistName.lowercase().split(" ").filter { it.length >= 3 }
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val results = json.optJSONArray("results") ?: return emptyList()
                for (i in 0 until results.length()) {
                    val pl = results.optJSONObject(i) ?: continue
                    val pid = pl.optString("id", "").trim()
                    val title = cleanHtml(pl.optString("title", "")).lowercase()
                    if (pid.isNotBlank() && (title.contains(artistName.lowercase()) || tokens.all { title.contains(it) })) {
                        candidateIds.add(pid)
                    }
                    if (candidateIds.size >= 3) break
                }
            }

            for (pid in candidateIds) {
                val detailUrl = "$BASE_URL?__call=playlist.getDetails&_format=json&_marker=0&api_version=4&ctx=android&listid=$pid"
                val dReq = Request.Builder().url(detailUrl).build()
                client.newCall(dReq).execute().use { dResp ->
                    if (!dResp.isSuccessful) return@use
                    val dJson = parseCleanJsonObject(dResp.body?.string().orEmpty()) ?: return@use
                    val plTitle = cleanHtml(dJson.optString("title", "$artistName Playlist"))
                    val plArt = dJson.optString("image", "").replace("150x150", "500x500")
                    val listArr = dJson.optJSONArray("list") ?: return@use
                    val tracks = mutableListOf<SongEntity>()
                    for (j in 0 until listArr.length()) {
                        val sItem = listArr.optJSONObject(j) ?: continue
                        parsePrimarySongItem(sItem, artistName, j)?.let { tracks.add(it) }
                    }
                    if (tracks.isNotEmpty()) {
                        playlists.add(
                            RemoteArtistPlaylist(
                                id = "online_pl_$pid",
                                title = plTitle,
                                description = "Official curated playlist • ${tracks.size} songs",
                                coverUri = plArt,
                                tracks = tracks
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Artist playlists search failed for '$artistName': ${e.message}")
        }
        return playlists
    }

    private fun fetchItunesArtistTracks(artistName: String, limit: Int = 80): List<SongEntity> {
        val songs = mutableListOf<SongEntity>()
        val seenIds = mutableSetOf<Long>()
        val countries = listOf("IN", "US")
        val nameTokens = artistName.lowercase().split(" ").filter { it.length >= 2 }
        for (country in countries) {
            try {
                val encoded = URLEncoder.encode(artistName, "UTF-8")
                val url = "https://itunes.apple.com/search?term=$encoded&country=$country&entity=song&limit=${minOf(limit, 50)}"
                val req = Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", CHROME_UA)
                    .addHeader("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return@use
                    val results = json.optJSONArray("results") ?: return@use
                    for (i in 0 until results.length()) {
                        val item = results.optJSONObject(i) ?: continue
                        val credit = cleanHtml(item.optString("artistName", ""))
                        if (!credit.contains(artistName, ignoreCase = true) &&
                            !(nameTokens.isNotEmpty() && nameTokens.all { credit.lowercase().contains(it) })
                        ) {
                            continue
                        }
                        val trackId = item.optLong("trackId", 0L)
                        val title = cleanHtml(item.optString("trackName", ""))
                        if (trackId == 0L || title.isBlank() || !seenIds.add(trackId)) continue
                        val previewUrl = item.optString("previewUrl", "").trim()
                        if (previewUrl.isBlank()) continue
                        val album = cleanHtml(item.optString("collectionName", "Single"))
                        val art = item.optString("artworkUrl100", "").replace("100x100", "500x500")
                        val durMs = item.optLong("trackTimeMillis", 240_000L).coerceAtLeast(30_000L)
                        val year = item.optString("releaseDate", "").take(4).toIntOrNull()
                        val genre = cleanHtml(item.optString("primaryGenreName", if (country == "US") "Pop" else "Bollywood"))
                            .ifBlank { if (country == "US") "Pop" else "Bollywood" }

                        songs.add(
                            SongEntity(
                                id = "itunes_$trackId",
                                title = title,
                                artist = credit,
                                album = album,
                                durationMs = durMs,
                                contentUri = previewUrl,
                                artworkUri = art,
                                genre = genre,
                                mood = "Chill",
                                lyrics = "Verified catalog track: $title by $credit ($album)",
                                isFavorite = false,
                                playCount = 0,
                                dateAdded = System.currentTimeMillis() - (i * 1000L),
                                isLocal = false,
                                language = when {
                                    genre.contains("Punjabi", true) -> "Punjabi"
                                    genre.contains("Tamil", true) -> "Tamil"
                                    genre.contains("Telugu", true) -> "Telugu"
                                    country == "US" && !genre.contains("Hindi", true) -> "English"
                                    else -> "Hindi"
                                },
                                subgenre = genre,
                                releaseYear = year,
                                isAvailable = true
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "iTunes artist track fetch ($country) failed for '$artistName': ${e.message}")
            }
        }
        return songs
    }

    private fun fetchItunesArtistAlbums(artistName: String, limit: Int = 25): List<RemoteArtistAlbum> {
        val albums = mutableListOf<RemoteArtistAlbum>()
        val seenNames = mutableSetOf<String>()
        val nameTokens = artistName.lowercase().split(" ").filter { it.length >= 2 }
        for (country in listOf("IN", "US")) {
            try {
                val encoded = URLEncoder.encode(artistName, "UTF-8")
                val url = "https://itunes.apple.com/search?term=$encoded&country=$country&entity=album&limit=$limit"
                val req = Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", CHROME_UA)
                    .addHeader("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return@use
                    val results = json.optJSONArray("results") ?: return@use
                    for (i in 0 until results.length()) {
                        val item = results.optJSONObject(i) ?: continue
                        val credit = cleanHtml(item.optString("artistName", ""))
                        if (!credit.contains(artistName, ignoreCase = true) &&
                            !(nameTokens.isNotEmpty() && nameTokens.all { credit.lowercase().contains(it) })
                        ) {
                            continue
                        }
                        val colId = item.optLong("collectionId", 0L).toString()
                        val colName = cleanHtml(item.optString("collectionName", ""))
                        val art = item.optString("artworkUrl100", "").replace("100x100", "500x500")
                        if (colName.isNotBlank() && seenNames.add(colName.lowercase())) {
                            albums.add(RemoteArtistAlbum(colId, colName, art, emptyList()))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "iTunes artist album fetch ($country) failed for '$artistName': ${e.message}")
            }
        }
        return albums
    }

    private fun extractPrimaryArtists(moreInfo: JSONObject): String {
        val artistMap = moreInfo.optJSONObject("artistMap")
        val primaryArtists = artistMap?.optJSONArray("primary_artists")
        if (primaryArtists != null && primaryArtists.length() > 0) {
            val names = mutableListOf<String>()
            for (j in 0 until minOf(primaryArtists.length(), 3)) {
                val n = primaryArtists.optJSONObject(j)?.optString("name", "")?.trim().orEmpty()
                if (n.isNotBlank() && !names.contains(n)) names.add(n)
            }
            if (names.isNotEmpty()) return names.joinToString(", ")
        }
        return ""
    }

    private fun normalizeApiLanguage(rawLang: String): String {
        return when (rawLang.trim().lowercase()) {
            "hindi" -> "Hindi"
            "english" -> "English"
            "punjabi" -> "Punjabi"
            "haryanvi" -> "Haryanvi"
            "bhojpuri" -> "Bhojpuri"
            "tamil" -> "Tamil"
            "telugu" -> "Telugu"
            "malayalam" -> "Malayalam"
            "kannada" -> "Kannada"
            "marathi" -> "Marathi"
            "bengali", "bangla" -> "Bengali"
            "gujarati" -> "Gujarati"
            "korean" -> "Korean"
            "spanish" -> "Spanish"
            "japanese" -> "Japanese"
            "instrumental" -> "Instrumental"
            else -> rawLang.trim().replaceFirstChar { it.uppercase() }
        }
    }

    private fun inferGenreFromQueryAndLang(query: String, lang: String, label: String): String {
        val q = query.lowercase()
        return when {
            q.contains("romantic") || q.contains("love") -> if (lang == "Punjabi") "Punjabi Romantic" else if (lang == "English") "Romantic Pop" else "Bollywood Romantic"
            q.contains("sad") || q.contains("heartbreak") -> if (lang == "Punjabi") "Punjabi Sad" else "Sad Romantic"
            q.contains("lofi") || q.contains("lo-fi") || q.contains("focus") || q.contains("study") -> "Lo-Fi / Focus"
            q.contains("workout") || q.contains("gym") -> "Workout / High Energy"
            q.contains("party") || q.contains("dance") || q.contains("bhangra") -> if (lang == "Punjabi") "Punjabi Party" else "Dance & Party"
            q.contains("devotional") || q.contains("bhajan") -> "Devotional"
            q.contains("rock") -> "Rock"
            q.contains("hip hop") || q.contains("hip-hop") || q.contains("rap") -> "Hip-Hop"
            lang == "Punjabi" -> "Punjabi Pop"
            lang == "English" -> "Global Pop"
            lang == "Haryanvi" -> "Haryanvi"
            lang == "Hindi" -> "Bollywood"
            label.isNotBlank() && label.length < 30 -> "$lang Pop"
            else -> if (lang.isNotBlank()) "$lang Music" else "Bollywood / Pop"
        }
    }

    private fun inferMoodFromQuery(query: String): String {
        val q = query.lowercase()
        return when {
            q.contains("romantic") || q.contains("love") -> "Romantic"
            q.contains("sad") || q.contains("heartbreak") || q.contains("breakup") -> "Sad"
            q.contains("emotional") -> "Emotional"
            q.contains("party") || q.contains("dance") -> "Party"
            q.contains("workout") || q.contains("gym") -> "Workout"
            q.contains("energetic") || q.contains("energy") -> "Energetic"
            q.contains("focus") || q.contains("study") -> "Focus"
            q.contains("calm") -> "Calm"
            q.contains("relax") -> "Relaxing"
            q.contains("motivat") -> "Motivational"
            q.contains("devotional") || q.contains("bhajan") -> "Devotional"
            q.contains("happy") || q.contains("feel good") -> "Happy"
            else -> "Chill"
        }
    }

    suspend fun getTrendingSongs(limit: Int = 25): List<SongEntity> {
        val liveCharts = fetchLiveChartsAndTrending()
        if (liveCharts.isNotEmpty()) {
            return liveCharts.take(limit)
        }
        val trendingQueries = listOf("trending hindi songs", "global top 50 english", "punjabi top hits")
        for (q in trendingQueries) {
            val results = searchSongs(q, limit)
            if (results.isNotEmpty()) {
                return results
            }
        }
        return emptyList()
    }

    /**
     * Fetches real-time curated charts from:
     * - JioSaavn Official Charts (`content.getCharts` + `webapi.getLaunchData`)
     * - Apple Music Top 25 India & Global US RSS Charts bridged to full-length 320kbps streams
     * - Audius Global Trending tracks
     */
    suspend fun fetchLiveChartsAndTrending(): List<SongEntity> = withContext(Dispatchers.IO) {
        liveChartsCache?.let { cached ->
            if ((System.currentTimeMillis() - cached.timestampMs) < ARTIST_CACHE_TTL_MS && cached.songs.isNotEmpty()) {
                return@withContext cached.songs
            }
        }

        val combined = mutableListOf<SongEntity>()
        val seenIds = mutableSetOf<String>()
        val seenTitleKeys = mutableSetOf<String>()

        fun addUniqueChartSongs(songs: List<SongEntity>) {
            for (s in songs) {
                val key = s.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
                if (seenIds.add(s.id) && (key.isBlank() || seenTitleKeys.add(key))) {
                    combined.add(s)
                }
            }
        }

        coroutineScope {
            val saavnChartsDeferred = async {
                val result = mutableListOf<SongEntity>()
                try {
                    val url = "$BASE_URL?__call=content.getCharts&_format=json&_marker=0&api_version=4&ctx=android"
                    val req = Request.Builder().url(url).addHeader("User-Agent", CHROME_UA).build()
                    val chartMetaList = mutableListOf<Pair<String, String>>()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val arr = parseCleanJsonArray(resp.body?.string().orEmpty())
                            if (arr != null) {
                                for (i in 0 until minOf(arr.length(), 6)) {
                                    val cObj = arr.optJSONObject(i) ?: continue
                                    val cid = cObj.optString("id", "").trim()
                                    val cTitle = cleanHtml(cObj.optString("title", "Top Charts"))
                                    if (cid.isNotBlank()) chartMetaList.add(cid to cTitle)
                                }
                            }
                        }
                    }
                    chartMetaList.map { (cid, cTitle) ->
                        async { fetchPlaylistDetailsBundle(cid, cTitle)?.tracks.orEmpty().take(15) }
                    }.awaitAll().flatten().let { result.addAll(it) }
                } catch (e: Exception) {
                    Log.w(TAG, "JioSaavn charts fetch failed: ${e.message}")
                }
                result
            }

            val launchTrendingDeferred = async {
                val result = mutableListOf<SongEntity>()
                try {
                    val url = "$BASE_URL?__call=webapi.getLaunchData&_format=json&_marker=0&api_version=4&ctx=web6dot0"
                    val req = Request.Builder().url(url).addHeader("User-Agent", CHROME_UA).build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val json = parseCleanJsonObject(resp.body?.string().orEmpty())
                            val arr = json?.optJSONArray("new_trending")
                            if (arr != null) {
                                for (i in 0 until arr.length()) {
                                    val item = arr.optJSONObject(i) ?: continue
                                    parsePrimarySongItem(item, "Trending Hits", i)?.let { result.add(it) }
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "JioSaavn launch trending failed: ${e.message}")
                }
                result
            }

            val appleIndiaDeferred = async { fetchAppleMusicChartTracks(country = "in", limit = 15) }
            val appleGlobalDeferred = async { fetchAppleMusicChartTracks(country = "us", limit = 15) }
            val audiusTrendingDeferred = async { fetchAudiusTrending(limit = 8) }
            val bollywoodHitsDeferred = async { searchSongs("top bollywood hits", 18) }
            val haryanviHitsDeferred = async { searchSongs("latest haryanvi hits", 18) }

            addUniqueChartSongs(saavnChartsDeferred.await())
            addUniqueChartSongs(launchTrendingDeferred.await())
            addUniqueChartSongs(bollywoodHitsDeferred.await())
            addUniqueChartSongs(haryanviHitsDeferred.await())

            val appleSeeds = (appleGlobalDeferred.await() + appleIndiaDeferred.await())
                .distinctBy { it.title.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "") }
                .take(24)
            for (chunk in appleSeeds.chunked(6)) {
                val resolved = chunk.map { seed ->
                    async { resolveSingleItunesTrackToJioSaavn(seed) }
                }.awaitAll().filter {
                    !it.id.startsWith("itunes_") &&
                        !it.id.startsWith("apple_") &&
                        !it.contentUri.contains("audio-ssl.itunes.apple.com") &&
                        it.contentUri.isNotBlank()
                }
                addUniqueChartSongs(resolved)
            }
            addUniqueChartSongs(audiusTrendingDeferred.await())
        }

        if (combined.isNotEmpty()) {
            liveChartsCache = CachedSearch(combined, System.currentTimeMillis())
        }
        combined
    }

    private fun fetchAppleMusicChartTracks(country: String, limit: Int): List<SongEntity> {
        val tracks = mutableListOf<SongEntity>()
        try {
            val safeCount = limit.coerceIn(5, 25)
            val url = "$APPLE_RSS_BASE/$country/music/most-played/$safeCount/songs.json"
            val req = Request.Builder()
                .url(url)
                .addHeader("User-Agent", CHROME_UA)
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val results = json.optJSONObject("feed")?.optJSONArray("results") ?: return emptyList()
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val title = cleanHtml(item.optString("name", ""))
                    val artist = cleanHtml(item.optString("artistName", ""))
                    val art = item.optString("artworkUrl100", "").replace("100x100bb", "500x500bb")
                        .replace("100x100", "500x500")
                    val id = item.optString("id", "").trim()
                    val genre = cleanHtml(
                        item.optJSONArray("genres")?.optJSONObject(0)?.optString("name", "").orEmpty()
                    ).ifBlank { if (country == "us") "Global Pop" else "Bollywood" }
                    val year = item.optString("releaseDate", "").take(4).toIntOrNull()
                    if (title.isBlank() || artist.isBlank() || id.isBlank()) continue
                    tracks.add(
                        SongEntity(
                            id = "apple_${country}_$id",
                            title = title,
                            artist = artist,
                            album = if (country == "us") "Global Top Charts" else "India Top Charts",
                            durationMs = 210_000L,
                            contentUri = "",
                            artworkUri = art,
                            genre = genre,
                            mood = "Happy",
                            lyrics = "Trending chart track: $title by $artist",
                            isFavorite = false,
                            playCount = (30 - i) * 500,
                            dateAdded = System.currentTimeMillis() - (i * 1000L),
                            isLocal = false,
                            language = if (country == "us") "English" else "Hindi",
                            subgenre = genre,
                            releaseYear = year,
                            isAvailable = true
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Apple Music RSS chart fetch ($country) failed: ${e.message}")
        }
        return tracks
    }

    suspend fun searchChartCatalog(chartTitle: String, limit: Int = 50): List<SongEntity> = withContext(Dispatchers.IO) {
        val lower = chartTitle.lowercase()
        when {
            lower.contains("global") -> {
                val appleUs = fetchAppleMusicChartTracks("us", 20)
                val resolvedApple = coroutineScope {
                    appleUs.chunked(6).flatMap { chunk ->
                        chunk.map { async { resolveSingleItunesTrackToJioSaavn(it) } }.awaitAll()
                    }.filter { it.contentUri.isNotBlank() && !it.contentUri.contains("audio-ssl.itunes.apple.com") }
                }
                val directGlobal = searchSongs("top english pop hits 2025", limit)
                (resolvedApple + directGlobal).distinctBy { it.id }.take(limit)
            }
            lower.contains("spotify") || lower.contains("apple") -> {
                val charts = fetchLiveChartsAndTrending()
                if (charts.isNotEmpty()) charts.take(limit) else searchSongs("top hits global india", limit)
            }
            lower.contains("india") -> {
                val appleIn = fetchAppleMusicChartTracks("in", 20)
                val resolvedIn = coroutineScope {
                    appleIn.chunked(6).flatMap { chunk ->
                        chunk.map { async { resolveSingleItunesTrackToJioSaavn(it) } }.awaitAll()
                    }.filter { it.contentUri.isNotBlank() && !it.contentUri.contains("audio-ssl.itunes.apple.com") }
                }
                val saavnIndia = searchSongs("top hindi punjabi hits", limit)
                (resolvedIn + saavnIndia).distinctBy { it.id }.take(limit)
            }
            lower.contains("haryanvi") -> {
                searchSongs("latest haryanvi hits masoom sharma dhanda nyoliwala", limit)
            }
            lower.contains("bollywood") || lower.contains("hindi") -> {
                searchSongs("top bollywood hindi hits arijit singh shreya ghoshal", limit)
            }
            lower.contains("punjabi") -> {
                searchSongs("trending punjabi haryanvi songs", limit)
            }
            lower.contains("90s") -> searchSongs("90s bollywood classic hits", limit)
            lower.contains("viral") -> {
                (fetchLiveChartsAndTrending().take(20) + searchSongs("viral trending reels songs", limit))
                    .distinctBy { it.id }
                    .take(limit)
            }
            else -> searchSongs(chartTitle, limit)
        }
    }

    /**
     * Resolves a singer's real face portrait from JioSaavn Artist Search, Deezer Artist API,
     * or their top release artwork, caching results in memory and SharedPreferences.
     */
    suspend fun resolveArtistPortrait(artistName: String): String = withContext(Dispatchers.IO) {
        val clean = artistName.trim()
        if (clean.isBlank()) return@withContext ""
        val key = clean.lowercase()
        artistPortraitCache[key]?.let { if (it.isNotBlank()) return@withContext it }

        portraitSemaphore.acquire()
        try {
            artistPortraitCache[key]?.let { if (it.isNotBlank()) return@withContext it }

            var resolved = ""
            // 1. Prefer verified JioSaavn official /artists/ portrait (500x500 — accurate for Bollywood, Haryanvi & Punjabi singers)
            val jio = findBestJioSaavnArtist(clean)?.second.orEmpty()
            if (jio.isNotBlank() && jio.contains("/artists/") &&
                !jio.contains("artist-default") && !jio.contains("default-artist")
            ) {
                resolved = upgradePortraitResolution(jio)
            }

            // 2. High-res 1000x1000 Deezer portrait ONLY with strict exact/normalized artist name verification
            val deezer = fetchDeezerArtistPortrait(clean)
            if (deezer.isNotBlank()) {
                // Use Deezer 1000x1000 when JioSaavn lacked an official /artists/ portrait
                // OR upgrade global/international stars when Deezer verified high-fan match exists
                if (resolved.isBlank()) {
                    resolved = deezer
                }
            } else if (resolved.isBlank() && jio.isNotBlank() && !jio.contains("artist-default")) {
                resolved = upgradePortraitResolution(jio)
            }

            // 3. Fallback to singer's authentic top song/single cover if neither artist directory has a headshot
            if (resolved.isBlank()) {
                val track = fetchPrimaryResults(clean, clean, 8, 1)
                    .filter { it.artist.contains(clean, ignoreCase = true) && it.artworkUri.isNotBlank() }
                    .maxByOrNull { albumAuthenticityScore(it, clean) }
                if (track != null) resolved = upgradePortraitResolution(track.artworkUri)
            }

            if (resolved.isNotBlank()) {
                resolved = upgradePortraitResolution(resolved)
                artistPortraitCache[key] = resolved
                schedulePortraitPersist()
            }
            resolved
        } finally {
            portraitSemaphore.release()
        }
    }

    private fun fetchDeezerArtistPortrait(artistName: String): String {
        return try {
            val encoded = URLEncoder.encode(artistName, "UTF-8")
            val url = "https://api.deezer.com/search/artist?q=$encoded&limit=5"
            val req = Request.Builder()
                .url(url)
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return ""
                val data = json.optJSONArray("data") ?: return ""
                val targetNorm = normalizeArtistToken(artistName)
                val targetTokens = targetNorm.split(" ").filter { it.length >= 2 }
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val candName = obj.optString("name", "")
                    val candNorm = normalizeArtistToken(candName)
                    val strictMatch = candNorm == targetNorm ||
                        (targetTokens.size >= 2 && targetTokens.all { candNorm.contains(it) } && candNorm.length <= targetNorm.length + 8)
                    if (!strictMatch) continue
                    val pic = obj.optString("picture_xl", "")
                        .ifBlank { obj.optString("picture_big", "") }
                        .ifBlank { obj.optString("picture_medium", "") }
                    if (pic.isNotBlank() && !pic.contains("artist//") && !pic.contains("/images/artist/000")) {
                        return upgradePortraitResolution(pic)
                    }
                }
                ""
            }
        } catch (e: Exception) {
            Log.w(TAG, "Deezer artist portrait lookup failed for '$artistName': ${e.message}")
            ""
        }
    }

    /**
     * Parses LRCLIB JSON response array (`https://lrclib.net/api/search?q=...`) cleanly into
     * structured lyric matches with snippet extraction.
     */
    fun parseLrclibResults(jsonBody: String, query: String): List<LrclibMatch> {
        val raw = jsonBody.trim()
        if (raw.isBlank() || !raw.startsWith("[")) return emptyList()
        val results = mutableListOf<LrclibMatch>()
        val seenKeys = mutableSetOf<String>()
        val queryTokens = query.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }

        try {
            val arr = JSONArray(raw)
            for (i in 0 until minOf(arr.length(), 15)) {
                val obj = arr.optJSONObject(i) ?: continue
                val track = obj.optString("trackName", "").trim()
                val artist = obj.optString("artistName", "").trim()
                val album = obj.optString("albumName", "").trim()
                val durSec = obj.optDouble("duration", 210.0)
                val synced = obj.optString("syncedLyrics", "").trim()
                val plain = obj.optString("plainLyrics", "").trim()
                val rawLyrics = synced.ifBlank { plain }
                if (track.isBlank() || artist.isBlank() || rawLyrics.isBlank()) continue

                val key = "${track.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")}|${artist.lowercase().split(",", "&").firstOrNull()?.trim().orEmpty()}"
                if (!seenKeys.add(key)) continue

                val snippet = rawLyrics
                    .split('\n')
                    .map { it.replace(Regex("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?]"), "").trim() }
                    .firstOrNull { line ->
                        line.isNotBlank() && queryTokens.count { tok -> line.lowercase().contains(tok) } >= minOf(2, queryTokens.size).coerceAtLeast(1)
                    }
                    ?: rawLyrics.replace(Regex("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?]"), "").lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()

                val cleanPlainLyrics = rawLyrics
                    .replace(Regex("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?]"), "")
                    .lines()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .joinToString("\n")

                results.add(
                    LrclibMatch(
                        trackName = track,
                        artistName = artist,
                        albumName = album.ifBlank { track },
                        durationMs = if (durSec >= 60.0) (durSec * 1000L).toLong() else 210_000L,
                        lyricsText = cleanPlainLyrics,
                        matchedSnippet = snippet.take(120)
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB JSON parse failed: ${e.message}")
        }

        // Prioritize candidates whose lyrics literally contain query tokens
        return results.sortedByDescending { item ->
            val lower = item.lyricsText.lowercase()
            queryTokens.count { lower.contains(it) }
        }
    }

    /**
     * Searches real synchronized/plain song lyrics worldwide (Bollywood, Haryanvi, Punjabi, Pop) via LRCLIB,
     * then resolves each matching track into a full 320kbps playable JioSaavn/Audius SongEntity.
     */
    suspend fun searchByLyricsOnline(query: String, maxSongs: Int = 6): List<SongEntity> = withContext(Dispatchers.IO) {
        val raw = query.trim()
        val clean = if (raw.any { it in '\u0900'..'\u097F' }) {
            com.example.core.search.SwarixElasticVectorSearchEngine.transliterateDevanagariToRoman(raw).ifBlank { raw }
        } else {
            raw
        }
        if (clean.length < 4) return@withContext emptyList()
        val curated = curatedExpandedQueries(raw)
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val url = "https://lrclib.net/api/search?q=$encoded"
        val req = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/json")
            .addHeader("User-Agent", "SwarixMusic/3.12 (Android)")
            .build()

        val lrcMatches = try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) emptyList() else parseLrclibResults(resp.body?.string().orEmpty(), clean)
            }
        } catch (e: Exception) {
            Log.w(TAG, "LRCLIB lyrics query failed for '$clean': ${e.message}")
            emptyList()
        }

        val fallbackList = if (lrcMatches.size < 2 && (curated.first.isNotEmpty() || curated.third.isNotEmpty())) {
            coroutineScope {
                val jSongs = curated.first.take(3).map { q1 -> async { fetchPrimaryResults(q1, clean, 6, 1) } }.awaitAll().flatten()
                val scSongs = curated.third.take(3).map { q2 -> async { fetchSoundCloudTracks(q2, limit = 4) } }.awaitAll().flatten()
                jSongs + scSongs
            }
        } else {
            emptyList()
        }

        if (lrcMatches.isEmpty() && fallbackList.isEmpty()) return@withContext emptyList()

        val resolvedLrc = if (lrcMatches.isNotEmpty()) {
            coroutineScope {
                lrcMatches.take(maxSongs.coerceIn(1, 8)).mapIndexed { idx, lrc ->
                    async {
                        val seedEntity = SongEntity(
                            id = "lrc_${lrc.trackName.hashCode()}_${lrc.artistName.hashCode()}_$idx",
                            title = lrc.trackName,
                            artist = lrc.artistName,
                            album = lrc.albumName,
                            durationMs = lrc.durationMs,
                            contentUri = "",
                            artworkUri = "",
                            genre = "Lyrics Match",
                            mood = "Chill",
                            lyrics = lrc.lyricsText,
                            isFavorite = false,
                            playCount = 0,
                            dateAdded = System.currentTimeMillis(),
                            isLocal = false,
                            language = "Hindi",
                            subgenre = "Lyrics Search",
                            releaseYear = null,
                            isAvailable = true
                        )
                        val resolved = resolveSingleItunesTrackToJioSaavn(seedEntity)
                        if (resolved.contentUri.isNotBlank() && resolved.isAvailable) {
                            resolved.copy(
                                lyrics = if (lrc.matchedSnippet.isNotBlank()) {
                                    "${lrc.matchedSnippet}\n${lrc.lyricsText}"
                                } else {
                                    lrc.lyricsText
                                }
                            )
                        } else {
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
        } else {
            emptyList()
        }
        (resolvedLrc + fallbackList).distinctBy { normSongDedupKey(it.title).ifBlank { it.id } }
    }
}

