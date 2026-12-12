package com.example.data.remote

import android.util.Log
import com.example.data.local.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object JioSaavnService {
    private const val TAG = "JioSaavnService"
    private const val DES_KEY = "38346591"
    private const val BASE_URL = "https://www.jiosaavn.com/api.php"

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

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

    suspend fun searchSongs(query: String, limit: Int = 80, page: Int = 1): List<SongEntity> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val songs = mutableListOf<SongEntity>()
        try {
            val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "$BASE_URL?__call=search.getResults&q=$encodedQuery&_format=json&_marker=0&api_version=4&ctx=android&n=$limit&p=$page"
            val request = Request.Builder()
                .url(url)
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36")
                .build()

            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext emptyList()
            val json = JSONObject(body)
            val results = json.optJSONArray("results") ?: return@withContext emptyList()

            for (i in 0 until results.length()) {
                val item = results.getJSONObject(i)
                val id = item.optString("id", "")
                if (id.isBlank()) continue
                val title = cleanHtml(item.optString("title", "Unknown Track"))
                val rawImage = item.optString("image", "")
                val hdImage = rawImage.replace("150x150", "500x500")

                val moreInfo = item.optJSONObject("more_info") ?: continue
                val encUrl = moreInfo.optString("encrypted_media_url", "")
                val audioUrl = decryptMediaUrl(encUrl)
                if (audioUrl.isBlank()) continue

                val singers = extractPrimaryArtists(moreInfo)
                val musicArtist = moreInfo.optString("music", "")
                val subtitle = item.optString("subtitle", "")
                val artist = cleanHtml(
                    when {
                        singers.isNotBlank() -> singers
                        musicArtist.isNotBlank() -> musicArtist
                        subtitle.isNotBlank() -> subtitle
                        else -> "Various Artists"
                    }
                )
                val album = cleanHtml(moreInfo.optString("album", "Swarix Music"))
                val durationSec = moreInfo.optString("duration", "240").toLongOrNull() ?: 240L
                val durationMs = durationSec * 1000L

                val apiLanguage = normalizeApiLanguage(
                    item.optString("language", "").ifBlank { moreInfo.optString("language", "") }
                )
                val year = item.optString("year", "").toIntOrNull()
                    ?: moreInfo.optString("release_date", "").take(4).toIntOrNull()
                val label = cleanHtml(moreInfo.optString("label", ""))
                val inferredGenre = inferGenreFromQueryAndLang(query, apiLanguage, label)
                val inferredMood = inferMoodFromQuery(query)

                songs.add(
                    SongEntity(
                        id = "online_$id",
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs,
                        contentUri = audioUrl,
                        artworkUri = hdImage,
                        genre = inferredGenre,
                        mood = inferredMood,
                        lyrics = "Streaming track: $title by $artist",
                        isFavorite = false,
                        playCount = 0,
                        dateAdded = System.currentTimeMillis() - (i * 1000L),
                        isLocal = false,
                        language = apiLanguage,
                        subgenre = inferredGenre,
                        releaseYear = year,
                        isAvailable = audioUrl.isNotBlank()
                    )
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Search query failed: $query (page=$page)", e)
        }
        songs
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

