package com.example.data.remote

import android.util.Log
import com.example.data.local.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object JioSaavnService {
    private const val TAG = "JioSaavnService"
    private const val DES_KEY = "38346591"
    private const val BASE_URL = "https://www.jiosaavn.com/api.php"
    private const val MIRROR_API_BASE = "https://jiosaavn-api-privatecvc2.vercel.app"
    private const val CACHE_TTL_MS = 3 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    private data class CachedSearch(
        val songs: List<SongEntity>,
        val timestampMs: Long
    )

    private val searchCache = ConcurrentHashMap<String, CachedSearch>()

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

    private fun normalizeMediaUrl(rawUrl: String, preferredBitrate: String = "320"): String {
        if (rawUrl.isBlank()) return ""
        val targetSuffix = when (preferredBitrate) {
            "96", "low", "datasaver" -> "_96.mp4"
            "160", "standard" -> "_160.mp4"
            else -> "_320.mp4"
        }
        return rawUrl.trim()
            .replace("_12.mp4", targetSuffix)
            .replace("_48.mp4", targetSuffix)
            .replace("_96.mp4", targetSuffix)
            .replace("_160.mp4", targetSuffix)
            .replace("_320.mp4", targetSuffix)
            .replace("http://", "https://")
    }

    suspend fun searchSongs(query: String, limit: Int = 80, page: Int = 1): List<SongEntity> = withContext(Dispatchers.IO) {
        val cleanQ = query.trim()
        if (cleanQ.isBlank()) return@withContext emptyList()

        val cacheKey = "${cleanQ.lowercase()}_${limit}_$page"
        searchCache[cacheKey]?.let { cached ->
            if ((System.currentTimeMillis() - cached.timestampMs) < CACHE_TTL_MS && cached.songs.isNotEmpty()) {
                return@withContext cached.songs
            }
        }

        val combined = mutableListOf<SongEntity>()
        val seenIds = mutableSetOf<String>()

        fun addUnique(list: List<SongEntity>) {
            for (s in list) {
                if (seenIds.add(s.id)) {
                    combined.add(s)
                }
            }
        }

        coroutineScope {
            val primaryP1Deferred = async { fetchPrimaryResults(cleanQ, cleanQ, minOf(limit, 50), page) }
            val mirrorDeferred = async { fetchMirrorResults(cleanQ, minOf(limit, 50), page) }
            val page2Deferred = if (limit > 40 && page == 1) {
                async { fetchPrimaryResults(cleanQ, cleanQ, 40, 2) }
            } else null

            addUnique(primaryP1Deferred.await())
            page2Deferred?.await()?.let { addUnique(it) }
            addUnique(mirrorDeferred.await())

            // Movie / Album fallback when a Bollywood film/album name yields few direct song titles
            if (combined.size < 20 && page == 1) {
                val albumTracks = fetchAlbumMatchingTracks(cleanQ)
                addUnique(albumTracks)
            }
        }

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
        val encUrl = moreInfo?.optString("encrypted_media_url", "").orEmpty()
            .ifBlank { item.optString("encrypted_media_url", "") }
        var audioUrl = decryptMediaUrl(encUrl)
        if (audioUrl.isBlank()) {
            val preview = moreInfo?.optString("media_preview_url", "").orEmpty()
                .ifBlank { moreInfo?.optString("vlink", "").orEmpty() }
                .ifBlank { item.optString("media_preview_url", "") }
            if (preview.isNotBlank()) {
                audioUrl = normalizeMediaUrl(
                    preview.replace("preview.saavncdn.com", "aac.saavncdn.com").replace("_96_p.mp4", "_320.mp4")
                )
            }
        }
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
            ?: (item.optString("duration", "240").toLongOrNull()) ?: 240L
        val durationMs = durationSec * 1000L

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
            playCount = 0,
            dateAdded = System.currentTimeMillis() - (index * 1000L),
            isLocal = false,
            language = apiLanguage,
            subgenre = inferredGenre,
            releaseYear = year,
            isAvailable = audioUrl.isNotBlank()
        )
    }

    private fun fetchMirrorResults(query: String, limit: Int, page: Int): List<SongEntity> {
        val songs = mutableListOf<SongEntity>()
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "$MIRROR_API_BASE/search/songs?query=$encoded&limit=$limit&page=$page"
            val request = Request.Builder()
                .url(url)
                .addHeader("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val json = parseCleanJsonObject(body) ?: return emptyList()
                val dataObj = json.optJSONObject("data") ?: return emptyList()
                val results: JSONArray = dataObj.optJSONArray("results") ?: return emptyList()

                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    val id = item.optString("id", "").trim()
                    if (id.isBlank()) continue

                    val downloadArr = item.optJSONArray("downloadUrl") ?: continue
                    var bestAudioUrl = ""
                    for (qIdx in 0 until downloadArr.length()) {
                        val dObj = downloadArr.optJSONObject(qIdx) ?: continue
                        val quality = dObj.optString("quality", "")
                        val link = dObj.optString("link", dObj.optString("url", ""))
                        if (link.isNotBlank()) {
                            bestAudioUrl = link
                            if (quality.contains("320")) break
                        }
                    }
                    if (bestAudioUrl.isBlank()) continue

                    val title = cleanHtml(item.optString("name", item.optString("title", "Unknown Track")))
                    val artist = cleanHtml(item.optString("primaryArtists", "Various Artists").ifBlank { "Various Artists" })
                    val albumObj = item.optJSONObject("album")
                    val album = cleanHtml(albumObj?.optString("name", "Swarix Music") ?: "Swarix Music")
                    val imageArr = item.optJSONArray("image")
                    var bestArt = ""
                    if (imageArr != null) {
                        for (imgIdx in 0 until imageArr.length()) {
                            val iObj = imageArr.optJSONObject(imgIdx) ?: continue
                            val link = iObj.optString("link", iObj.optString("url", ""))
                            if (link.isNotBlank()) bestArt = link
                        }
                    }
                    val durationSec = item.optString("duration", "240").toLongOrNull() ?: 240L
                    val apiLanguage = normalizeApiLanguage(item.optString("language", ""))
                    val year = item.optString("year", "").toIntOrNull()
                    val label = cleanHtml(item.optString("label", ""))
                    val inferredGenre = inferGenreFromQueryAndLang(query, apiLanguage, label)
                    val inferredMood = inferMoodFromQuery(query)

                    songs.add(
                        SongEntity(
                            id = "online_$id",
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationSec * 1000L,
                            contentUri = normalizeMediaUrl(bestAudioUrl),
                            artworkUri = bestArt.replace("150x150", "500x500"),
                            genre = inferredGenre,
                            mood = inferredMood,
                            lyrics = "Streaming track: $title by $artist ($album)",
                            isFavorite = false,
                            playCount = 0,
                            dateAdded = System.currentTimeMillis() - (i * 1000L),
                            isLocal = false,
                            language = apiLanguage,
                            subgenre = inferredGenre,
                            releaseYear = year,
                            isAvailable = true
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Mirror JioSaavn search failed for '$query': ${e.message}")
        }
        return songs
    }

    private fun fetchAlbumMatchingTracks(query: String): List<SongEntity> {
        val tracks = mutableListOf<SongEntity>()
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val albumSearchUrl = "$BASE_URL?__call=search.getAlbumResults&q=$encoded&_format=json&_marker=0&api_version=4&ctx=android&n=3&p=1"
            val req = Request.Builder().url(albumSearchUrl).build()
            val albumIds = mutableListOf<String>()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val results = json.optJSONArray("results") ?: return emptyList()
                for (i in 0 until minOf(results.length(), 2)) {
                    val albumId = results.optJSONObject(i)?.optString("id", "").orEmpty()
                    if (albumId.isNotBlank()) albumIds.add(albumId)
                }
            }
            for (albumId in albumIds) {
                val detailUrl = "$BASE_URL?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=android&albumid=$albumId"
                val detailReq = Request.Builder().url(detailUrl).build()
                client.newCall(detailReq).execute().use { dResp ->
                    if (!dResp.isSuccessful) return@use
                    val dJson = parseCleanJsonObject(dResp.body?.string().orEmpty()) ?: return@use
                    val listArr = dJson.optJSONArray("list") ?: return@use
                    for (j in 0 until listArr.length()) {
                        val sItem = listArr.optJSONObject(j) ?: continue
                        parsePrimarySongItem(sItem, query, j)?.let { tracks.add(it) }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Album fallback search failed for '$query': ${e.message}")
        }
        return tracks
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
        val trendingQueries = listOf("trending hindi songs", "top bollywood hits", "punjabi top hits")
        for (q in trendingQueries) {
            val results = searchSongs(q, limit)
            if (results.isNotEmpty()) {
                return results
            }
        }
        return emptyList()
    }
}

