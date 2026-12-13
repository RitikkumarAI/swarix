package com.example.core.search

import com.example.core.model.Song

data class ScoredSearchResult(
    val song: Song,
    val score: Double,
    val matchedLyricSnippet: String? = null,
    val matchType: String = "TITLE"
)

/**
 * Advanced Multi-Signal Search Engine with Typo Tolerance,
 * Phonetic Transliteration, and Multilingual Ranking.
 */
object SmartSearchEngine {

    private val REGEX_WHITESPACE = Regex("\\s+")

    /**
     * Calculates the Levenshtein edit distance between two strings using O(min(m, n)) space.
     */
    fun levenshteinDistance(s1: String, s2: String): Int {
        if (s1 == s2) return 0
        if (s1.isEmpty()) return s2.length
        if (s2.isEmpty()) return s1.length

        var prev = IntArray(s2.length + 1) { it }
        var curr = IntArray(s2.length + 1)

        for (i in 1..s1.length) {
            curr[0] = i
            val c1 = s1[i - 1].lowercaseChar()
            for (j in 1..s2.length) {
                val cost = if (c1 == s2[j - 1].lowercaseChar()) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[s2.length]
    }

    /**
     * Checks if two words match fuzzily with allowed typo tolerance.
     */
    fun isFuzzyMatch(word1: String, word2: String, maxDistance: Int = 2): Boolean {
        if (word1.equals(word2, ignoreCase = true)) return true
        if (word1.contains(word2, ignoreCase = true) || word2.contains(word1, ignoreCase = true)) return true
        // When matching a single token against a multi-word title/artist, check word tokens directly
        if (word2.contains(' ')) {
            val parts = word2.split(REGEX_WHITESPACE)
            for (part in parts) {
                if (part.isNotBlank() && isFuzzyMatch(word1, part, maxDistance)) return true
            }
            return false
        }
        val lenDiff = kotlin.math.abs(word1.length - word2.length)
        if (lenDiff > maxDistance) return false
        return levenshteinDistance(word1, word2) <= maxDistance
    }

    /**
     * Ranks catalog songs for a search query using multi-field relevance scoring.
     */
    fun rankSongsForQuery(
        query: String,
        catalog: List<Song>,
        limit: Int = 100
    ): List<ScoredSearchResult> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()

        val lowerQuery = trimmed.lowercase()
        val phoneticQuery = LyricsSearchEngine.normalizePhonetic(trimmed)
        val queryTokens = lowerQuery.split(REGEX_WHITESPACE).filter { it.isNotBlank() }

        val scoredResults = mutableListOf<ScoredSearchResult>()

        for (song in catalog) {
            var score = 0.0
            var lyricSnippet: String? = null
            var matchType = "TITLE"

            val lowerTitle = song.title.lowercase()
            val cleanBaseTitle = lowerTitle
                .substringBefore("(from")
                .substringBefore("[from")
                .substringBefore(" - from")
                .substringBefore("(official")
                .substringBefore("[official")
                .trim()
            val lowerArtist = song.artist.lowercase()
            val lowerAlbum = song.album.lowercase()
            val lowerGenre = song.genre.lowercase()
            val lowerMood = song.mood.lowercase()
            val phoneticTitle = LyricsSearchEngine.normalizePhonetic(song.title)
            val phoneticBase = LyricsSearchEngine.normalizePhonetic(cleanBaseTitle)

            // 1. Exact Title Match (original hit title prioritized over remixes/covers)
            if (lowerTitle == lowerQuery || phoneticTitle == phoneticQuery) {
                score += 165.0
                matchType = "EXACT_TITLE"
            } else if (cleanBaseTitle == lowerQuery || phoneticBase == phoneticQuery) {
                score += 145.0
                matchType = "EXACT_TITLE"
            }
            // 2. Title Starts With Query
            else if (lowerTitle.startsWith(lowerQuery) || phoneticTitle.startsWith(phoneticQuery)) {
                score += 105.0
                matchType = "TITLE_PREFIX"
            }
            // 3. Substring in Title
            else if (lowerTitle.contains(lowerQuery) || phoneticTitle.contains(phoneticQuery)) {
                score += 75.0
                matchType = "TITLE_SUBSTRING"
            }

            // 4. Artist Match
            if (lowerArtist.equals(lowerQuery, ignoreCase = true)) {
                score += 85.0
                matchType = "ARTIST_EXACT"
            } else if (lowerArtist.contains(lowerQuery)) {
                score += 60.0
                if (matchType == "TITLE") matchType = "ARTIST"
            }

            // 5. Token Level Word Matches
            var tokenHits = 0
            for (token in queryTokens) {
                if (lowerTitle.contains(token) || lowerArtist.contains(token)) {
                    tokenHits++
                } else if (isFuzzyMatch(token, lowerTitle) || isFuzzyMatch(token, lowerArtist)) {
                    tokenHits++
                    score += 15.0
                }
            }
            if (tokenHits > 0) {
                score += (tokenHits.toDouble() / queryTokens.size.toDouble()) * 40.0
            }

            // 6. Typo Tolerance for full query against title
            if (score == 0.0 && trimmed.length >= 4) {
                val distance = levenshteinDistance(lowerTitle.take(trimmed.length), lowerQuery)
                if (distance <= 2) {
                    score += (35.0 - (distance * 10))
                    matchType = "TYPO_FUZZY"
                }
            }

            // 7. Album, Genre, Mood matches
            if (lowerAlbum.contains(lowerQuery)) score += 25.0
            if (lowerGenre.contains(lowerQuery)) score += 20.0
            if (lowerMood.contains(lowerQuery)) score += 20.0

            // 8. Lyrics Search Match
            val lyricMatch = LyricsSearchEngine.searchSongLyrics(song, trimmed)
            if (lyricMatch != null) {
                score += (lyricMatch.matchScore * 0.7) // up to 70 points
                lyricSnippet = lyricMatch.matchedSnippet
                if (score < 60.0) matchType = "LYRICS"
            }

            // 9. Popularity (play_count), Trending Recency, Full-Length & Derivative Filtering
            if (song.isFavorite) score += 8.0
            if (song.playCount > 0) {
                score += (kotlin.math.ln(song.playCount.toDouble() + 1.0) * 16.0).coerceAtMost(135.0)
            }
            val yr = song.releaseYear ?: 0
            score += when {
                yr >= 2025 -> 32.0
                yr >= 2023 -> 24.0
                yr >= 2020 -> 15.0
                yr >= 2015 -> 8.0
                else -> 0.0
            }
            if (song.durationMs >= 120_000L) {
                score += 20.0
            } else if (song.durationMs in 1L..59_999L) {
                score -= 100.0
            }
            val derivativeKeywords = listOf(
                "lofi", "lo-fi", "slowed", "reverb", "remix", "8d",
                "karaoke", "instrumental", "ringtone", "cover", "mashup", "sped up", "nightcore"
            )
            val isDerivative = derivativeKeywords.any { kw -> lowerTitle.contains(kw) && !lowerQuery.contains(kw) }
            if (isDerivative) {
                score -= 95.0
            }

            if (score > 15.0) {
                scoredResults.add(ScoredSearchResult(song, score, lyricSnippet, matchType))
            }
        }

        return scoredResults
            .sortedByDescending { it.score }
            .distinctBy { it.song.id }
            .take(limit)
    }
}
