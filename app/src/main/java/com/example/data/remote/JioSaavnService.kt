package com.example.data.remote

import android.util.Log
import com.example.data.local.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
    private const val MIRROR_API_BASE = "https://jiosaavn-api-privatecvc2.vercel.app"
    private const val CACHE_TTL_MS = 3 * 60 * 1000L
    private const val ARTIST_CACHE_TTL_MS = 10 * 60 * 1000L

    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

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
    @Volatile private var portraitPrefs: android.content.SharedPreferences? = null

    fun initPortraitCache(context: android.content.Context) {
        if (portraitPrefs != null) return
        val prefs = context.applicationContext.getSharedPreferences("swarix_artist_portraits", android.content.Context.MODE_PRIVATE)
        portraitPrefs = prefs
        prefs.all.forEach { (k, v) ->
            val str = v as? String
            if (!str.isNullOrBlank() && !str.contains("wikimedia") && !str.contains("unsplash")) {
                artistPortraitCache[k] = str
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
            .replace("150x150", "500x500")
            .replace("50x50", "500x500")
            .replace("/250x250-", "/1000x1000-")
            .replace("/500x500-", "/1000x1000-")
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
            ?: (item.optString("duration", "")?.toLongOrNull()) ?: 0L
        // Reject ringtone / 30s preview fragments when a full song stream isn't provided
        if (durationSec in 1L..44L) return null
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
                    parseMirrorSongObject(item, query, i)?.let { songs.add(it) }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Mirror JioSaavn search failed for '$query': ${e.message}")
        }
        return songs
    }

    private fun parseMirrorSongObject(item: JSONObject, contextQuery: String, index: Int): SongEntity? {
        val id = item.optString("id", "").trim()
        if (id.isBlank()) return null

        val downloadArr = item.optJSONArray("downloadUrl") ?: return null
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
        if (bestAudioUrl.isBlank()) return null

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
        val durationSec = item.optString("duration", "").toLongOrNull() ?: item.optLong("duration", 0L)
        if (durationSec in 1L..44L) return null
        val rawPlays = item.optLong("playCount", 0L).let { if (it > 0L) it else item.optString("playCount", "").toLongOrNull() ?: 0L }
        val scaledPopularity = (rawPlays / 10_000L).toInt().coerceIn(0, 50_000)
        val apiLanguage = normalizeApiLanguage(item.optString("language", ""))
        val year = item.optString("year", "").toIntOrNull()
        val label = cleanHtml(item.optString("label", ""))
        val inferredGenre = inferGenreFromQueryAndLang(contextQuery, apiLanguage, label)
        val inferredMood = inferMoodFromQuery(contextQuery)

        return SongEntity(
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
            playCount = scaledPopularity,
            dateAdded = System.currentTimeMillis() - (index * 1000L),
            isLocal = false,
            language = apiLanguage,
            subgenre = inferredGenre,
            releaseYear = year,
            isAvailable = true
        )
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

        val allSongs = mutableListOf<SongEntity>()
        val seenIds = mutableSetOf<String>()
        val seenTitleKeys = mutableSetOf<String>()
        val albumsList = mutableListOf<RemoteArtistAlbum>()
        val playlistsList = mutableListOf<RemoteArtistPlaylist>()
        var artistArtwork = ""

        fun normTitleKey(t: String): String {
            return t.lowercase()
                .substringBefore("(from")
                .substringBefore("[from")
                .replace(Regex("[^a-z0-9]"), "")
                .trim()
        }

        fun matchesArtistCredit(credit: String, target: String): Boolean {
            if (credit.contains(target, ignoreCase = true)) return true
            val tokens = target.lowercase().split(" ").filter { it.length >= 3 }
            return tokens.isNotEmpty() && tokens.all { credit.lowercase().contains(it) }
        }

        fun addSongUnique(song: SongEntity) {
            val tKey = normTitleKey(song.title)
            if (seenIds.add(song.id) && (tKey.isBlank() || seenTitleKeys.add(tKey))) {
                allSongs.add(song)
            }
        }

        coroutineScope {
            val jioArtistDeferred = async { findBestJioSaavnArtist(cleanName) }
            val iTunesTracksDeferred = async { fetchItunesArtistTracks(cleanName, limit = 100) }
            val iTunesAlbumsDeferred = async { fetchItunesArtistAlbums(cleanName, limit = 25) }
            val publicPlaylistsDeferred = async { fetchArtistPublicPlaylists(cleanName) }
            val directQueryDeferred = async {
                fetchPrimaryResults(cleanName, cleanName, 40, 1)
                    .filter { matchesArtistCredit(it.artist, cleanName) }
            }

            val bestArtist = jioArtistDeferred.await()
            if (bestArtist != null) {
                artistArtwork = bestArtist.second
                // Fetch 4 pages of artist songs + top 2 pages of artist albums in parallel
                val pageDeferreds = (1..4).map { p ->
                    async { fetchJioSaavnArtistSongsPage(bestArtist.first, cleanName, p) }
                }
                val artistAlbumsDeferred = async { fetchJioSaavnArtistAlbums(bestArtist.first, cleanName) }

                pageDeferreds.awaitAll().flatten().forEach { addSongUnique(it) }
                val fetchedAlbums = artistAlbumsDeferred.await()
                albumsList.addAll(fetchedAlbums)
                fetchedAlbums.flatMap { it.tracks }.forEach { addSongUnique(it) }
            }

            directQueryDeferred.await().forEach { addSongUnique(it) }

            val publicPlaylists = publicPlaylistsDeferred.await()
            playlistsList.addAll(publicPlaylists)
            publicPlaylists.flatMap { it.tracks }.forEach { addSongUnique(it) }

            // Bridge iTunes verified tracks (handles artists delisted from JioSaavn index such as Atif Aslam / RFAK)
            val iTunesTracks = iTunesTracksDeferred.await()
            val unresolvedForBridge = iTunesTracks.filter { track ->
                val tKey = normTitleKey(track.title)
                tKey.isNotBlank() && !seenTitleKeys.contains(tKey)
            }

            // Resolve full-length 320kbps JioSaavn streams for missing iTunes catalog tracks in bounded batches;
            // NEVER serve raw 30-second iTunes previews pretending to be full songs.
            val bridgeTargets = unresolvedForBridge.take(15)
            for (chunk in bridgeTargets.chunked(5)) {
                val bridgedSongs = chunk.map { itunesSong ->
                    async { resolveSingleItunesTrackToJioSaavn(itunesSong) }
                }.awaitAll()
                bridgedSongs
                    .filter { !it.id.startsWith("itunes_") && !it.contentUri.contains("audio-ssl.itunes.apple.com") }
                    .forEach { addSongUnique(it) }
            }

            // Include iTunes albums if albums list is sparse
            val iTunesAlbums = iTunesAlbumsDeferred.await()
            for (ialb in iTunesAlbums) {
                if (albumsList.none { it.title.equals(ialb.title, ignoreCase = true) }) {
                    val matchingTracks = allSongs.filter {
                        it.album.equals(ialb.title, ignoreCase = true) ||
                            it.album.contains(ialb.title, ignoreCase = true)
                    }
                    albumsList.add(ialb.copy(tracks = matchingTracks))
                }
            }
        }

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
     * Upgrades an iTunes catalog discovery entry to a full-length 320kbps JioSaavn stream on demand.
     */
    suspend fun resolvePlayableSong(song: com.example.core.model.Song): com.example.core.model.Song = withContext(Dispatchers.IO) {
        if (!song.id.startsWith("itunes_") && !song.contentUri.contains("audio-ssl.itunes.apple.com")) {
            return@withContext song
        }
        val cleanTitle = song.title.substringBefore("(From").substringBefore("[From").trim()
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
        if (resolved.contentUri.isNotBlank() && resolved.contentUri != song.contentUri) {
            song.copy(
                contentUri = resolved.contentUri,
                durationMs = maxOf(song.durationMs, resolved.durationMs),
                artworkUri = song.artworkUri.ifBlank { resolved.artworkUri }
            )
        } else {
            song
        }
    }

    private fun resolveSingleItunesTrackToJioSaavn(itunesSong: SongEntity): SongEntity {
        val cleanTitle = itunesSong.title
            .substringBefore("(From")
            .substringBefore("[From")
            .substringBefore(" - ")
            .trim()
        val albumClean = itunesSong.album
            .substringBefore("(Original")
            .substringBefore(" - Single")
            .trim()
        val queryWithAlbum = if (albumClean.isNotBlank() && !albumClean.equals(cleanTitle, ignoreCase = true)) {
            "$cleanTitle $albumClean"
        } else {
            cleanTitle
        }

        val primaryCandidates = fetchPrimaryResults(queryWithAlbum, itunesSong.artist, 8, 1)
        val candidates = if (primaryCandidates.isNotEmpty()) {
            primaryCandidates
        } else {
            (fetchMirrorResults(queryWithAlbum, 8, 1) +
                fetchPrimaryResults(cleanTitle, itunesSong.artist, 8, 1))
                .distinctBy { it.id }
        }

        val normItunesTitle = cleanTitle.lowercase()
            .replace(Regex("[^a-z0-9]"), "")
        val match = candidates.firstOrNull { cand ->
            val ct = cand.title.lowercase()
            val normCand = ct.substringBefore("(from")
                .substringBefore("[from")
                .substringBefore(" - from")
                .replace(Regex("[^a-z0-9]"), "")
            val fullLengthOk = cand.durationMs <= 0L || cand.durationMs >= 60_000L
            val junkVersion = ct.contains("instrumental") || ct.contains("karaoke") ||
                ct.contains("mashup") || ct.contains("8d") || ct.contains("ringtone")
            val artistOk = itunesSong.artist.isBlank() ||
                cand.artist.contains(itunesSong.artist.split(" ").firstOrNull().orEmpty(), ignoreCase = true) ||
                normCand == normItunesTitle
            fullLengthOk && !junkVersion && artistOk &&
                (normCand == normItunesTitle ||
                    (normItunesTitle.length >= 4 && normCand.startsWith(normItunesTitle) && normCand.length <= normItunesTitle.length + 12))
        }

        return if (match != null && match.contentUri.isNotBlank() && !match.contentUri.contains("audio-ssl.itunes.apple.com")) {
            match.copy(
                title = itunesSong.title.ifBlank { match.title },
                artist = itunesSong.artist.ifBlank { match.artist },
                album = itunesSong.album.ifBlank { match.album },
                durationMs = if (match.durationMs >= 60_000L) match.durationMs else itunesSong.durationMs,
                artworkUri = itunesSong.artworkUri.ifBlank { match.artworkUri },
                language = itunesSong.language.ifBlank { match.language },
                releaseYear = itunesSong.releaseYear ?: match.releaseYear
            )
        } else {
            itunesSong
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
                // Prefer exact solo artist name over compound multi-artist strings
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    val name = cleanHtml(obj.optString("name", ""))
                    if (name.equals(artistName, ignoreCase = true)) {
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

    private fun fetchJioSaavnArtistSongsPage(artistId: String, artistName: String, page: Int): List<SongEntity> {
        val songs = mutableListOf<SongEntity>()
        try {
            val url = "$MIRROR_API_BASE/artists/$artistId/songs?page=$page"
            val req = Request.Builder().url(url).addHeader("Accept", "application/json").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val dataObj = json.optJSONObject("data") ?: return emptyList()
                val results = dataObj.optJSONArray("results") ?: return emptyList()
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    parseMirrorSongObject(item, artistName, (page - 1) * 10 + i)?.let { songs.add(it) }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Artist songs page $page failed for $artistId: ${e.message}")
        }
        return songs
    }

    private fun fetchJioSaavnArtistAlbums(artistId: String, artistName: String): List<RemoteArtistAlbum> {
        val albums = mutableListOf<RemoteArtistAlbum>()
        try {
            val url = "$MIRROR_API_BASE/artists/$artistId/albums?page=1"
            val req = Request.Builder().url(url).addHeader("Accept", "application/json").build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val results = json.optJSONObject("data")?.optJSONArray("results") ?: return emptyList()
                for (i in 0 until minOf(results.length(), 8)) {
                    val albObj = results.optJSONObject(i) ?: continue
                    val albId = albObj.optString("id", "").trim()
                    val albTitle = cleanHtml(albObj.optString("name", ""))
                    if (albId.isBlank() || albTitle.isBlank()) continue
                    val imageArr = albObj.optJSONArray("image")
                    var albArt = ""
                    if (imageArr != null && imageArr.length() > 0) {
                        albArt = imageArr.optJSONObject(imageArr.length() - 1)?.optString("link", "").orEmpty()
                    }
                    val albTracks = fetchAlbumDetailsById(albId, artistName)
                    albums.add(RemoteArtistAlbum(albId, albTitle, albArt.replace("150x150", "500x500"), albTracks))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Artist albums fetch failed for $artistId: ${e.message}")
        }
        return albums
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

    private fun fetchItunesArtistTracks(artistName: String, limit: Int = 100): List<SongEntity> {
        val songs = mutableListOf<SongEntity>()
        try {
            val encoded = URLEncoder.encode(artistName, "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encoded&country=IN&entity=song&limit=$limit"
            val req = Request.Builder().url(url).addHeader("Accept", "application/json").build()
            val nameTokens = artistName.lowercase().split(" ").filter { it.length >= 2 }
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val results = json.optJSONArray("results") ?: return emptyList()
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
                    if (trackId == 0L || title.isBlank()) continue
                    val previewUrl = item.optString("previewUrl", "").trim()
                    if (previewUrl.isBlank()) continue
                    val album = cleanHtml(item.optString("collectionName", "Single"))
                    val art = item.optString("artworkUrl100", "").replace("100x100", "500x500")
                    val durMs = item.optLong("trackTimeMillis", 240_000L).coerceAtLeast(30_000L)
                    val year = item.optString("releaseDate", "").take(4).toIntOrNull()
                    val genre = cleanHtml(item.optString("primaryGenreName", "Bollywood")).ifBlank { "Bollywood" }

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
                            language = if (genre.contains("Punjabi", true)) "Punjabi"
                            else if (genre.contains("Tamil", true)) "Tamil"
                            else if (genre.contains("Telugu", true)) "Telugu"
                            else "Hindi",
                            subgenre = genre,
                            releaseYear = year,
                            isAvailable = true
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "iTunes artist track fetch failed for '$artistName': ${e.message}")
        }
        return songs
    }

    private fun fetchItunesArtistAlbums(artistName: String, limit: Int = 25): List<RemoteArtistAlbum> {
        val albums = mutableListOf<RemoteArtistAlbum>()
        try {
            val encoded = URLEncoder.encode(artistName, "UTF-8")
            val url = "https://itunes.apple.com/search?term=$encoded&country=IN&entity=album&limit=$limit"
            val req = Request.Builder().url(url).addHeader("Accept", "application/json").build()
            val nameTokens = artistName.lowercase().split(" ").filter { it.length >= 2 }
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return emptyList()
                val results = json.optJSONArray("results") ?: return emptyList()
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
                    if (colName.isNotBlank()) {
                        albums.add(RemoteArtistAlbum(colId, colName, art, emptyList()))
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "iTunes artist album fetch failed for '$artistName': ${e.message}")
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
            // 1. Prefer Deezer XL/Big Artist Portraits (1000x1000 / 500x500 clean studio face photos)
            resolved = fetchDeezerArtistPortrait(clean)

            // 2. JioSaavn Artist API (500x500)
            if (resolved.isBlank()) {
                val jio = findBestJioSaavnArtist(clean)?.second.orEmpty()
                if (jio.isNotBlank() && !jio.contains("artist-default") && !jio.contains("default-artist")) {
                    resolved = upgradePortraitResolution(jio)
                }
            }

            // 3. Fallback to singer's primary JioSaavn top track artwork
            if (resolved.isBlank()) {
                val track = fetchPrimaryResults(clean, clean, 5, 1)
                    .firstOrNull { it.artist.contains(clean, ignoreCase = true) && it.artworkUri.isNotBlank() }
                if (track != null) resolved = upgradePortraitResolution(track.artworkUri)
            }

            if (resolved.isNotBlank()) {
                resolved = upgradePortraitResolution(resolved)
                artistPortraitCache[key] = resolved
                portraitPrefs?.edit()?.putString(key, resolved)?.apply()
            }
            resolved
        } finally {
            portraitSemaphore.release()
        }
    }

    private fun fetchDeezerArtistPortrait(artistName: String): String {
        return try {
            val encoded = URLEncoder.encode(artistName, "UTF-8")
            val url = "https://api.deezer.com/search/artist?q=$encoded&limit=3"
            val req = Request.Builder()
                .url(url)
                .addHeader("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return ""
                val json = parseCleanJsonObject(resp.body?.string().orEmpty()) ?: return ""
                val data = json.optJSONArray("data") ?: return ""
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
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
}

