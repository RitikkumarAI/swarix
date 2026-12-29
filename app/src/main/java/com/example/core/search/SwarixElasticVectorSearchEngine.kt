package com.example.core.search

import com.example.core.catalog.ArtistCatalogRegistry
import com.example.core.model.Song
import com.example.core.recommendation.SpotifyTwoTowerModel
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sqrt

enum class SearchMatchKind(val badgeLabel: String) {
    EXACT("Exact Match"),
    ELASTIC_BM25("Smart Match"),
    FUZZY_TYPO("Fuzzy / Typo"),
    PHONETIC("Sound Match"),
    LYRICS("Lyrics Match"),
    VECTOR_SEMANTIC("Vector Similar")
}

data class ElasticVectorHit(
    val song: Song,
    val totalScore: Float,
    val bm25Score: Float,
    val vectorScore: Float,
    val fuzzyScore: Float,
    val lyricScore: Float,
    val matchKind: SearchMatchKind,
    val matchedSnippet: String? = null
)

data class ElasticVectorSearchResponse(
    val query: String,
    val correctedQuery: String? = null,
    val primaryHits: List<ElasticVectorHit>,
    val lyricHits: List<ElasticVectorHit>,
    val fuzzyHits: List<ElasticVectorHit>,
    val relatedVectorSongs: List<ElasticVectorHit>
)

/**
 * Unified Elasticsearch-style BM25 + Hybrid Vector + Typo-Tolerant + Lyrics Search Engine.
 *
 * Capabilities:
 * 1. Multi-field BM25 ranking with corpus-level IDF weighting across title, artist, album, mood, genre, and lyrics.
 * 2. Damerau-Levenshtein optimal string alignment + transliteration-aware phonetic skeleton matching
 *    for spelling mistakes (e.g., "kseriya", "masom shrma", "arjit sing").
 * 3. Automatic "Did you mean?" spell correction suggestion built from ArtistCatalogRegistry and song vocabulary.
 * 4. Character tri-gram sparse vector cosine + 16-d SpotifyTwoTowerModel dense sonic vector retrieval
 *    surfacing nearby & related songs (`relatedVectorSongs`).
 * 5. Full lyric phrase/token search extracting matching verse snippets (`matchedSnippet`).
 */
object SwarixElasticVectorSearchEngine {

    private val COMMON_WORDS = setOf(
        "the", "and", "for", "from", "with", "song", "songs", "music", "track", "audio",
        "feat", "ft", "mp3", "full", "new", "hit", "hits", "best", "top", "official", "video",
        "ki", "ka", "ke", "se", "me", "mein", "ko", "hai", "ho", "tu", "main", "hum"
    )

    // Curated high-frequency Bollywood, Haryanvi & Global vocabulary aiding spell-correction even on cold start
    private val SEED_VOCABULARY = listOf(
        "kesariya", "chaleya", "apna bana le", "tum hi ho", "raataan lambiyan", "satranga",
        "pasoori", "heer", "ranjha", "shayad", "khairiyat", "ve kamleya", "sajni", "akhiyaan",
        "balam thanedar", "mard", "52 gaj ka daman", "kale je libaas", "dhanda nyoliwala",
        "masoom sharma", "gulzaar chhaniwala", "khasa aala chahar", "renuka panwar",
        "ruchika jangid", "bintu pabra", "sumit goswami", "pranjal dahiya", "sapna choudhary",
        "arijit singh", "diljit dosanjh", "karan aujla", "sidhu moose wala", "shubh",
        "shreya ghoshal", "jubin nautiyal", "kishore kumar", "lata mangeshkar", "atif aslam"
    )

    private val WHITESPACE_RE = Regex("\\s+")
    private val NON_ALNUM_RE = Regex("[^\\p{L}\\p{N}\\s]")
    private val DOUBLE_CHAR_RE = Regex("(.)\\1+")

    fun transliterateDevanagariToRoman(input: String): String {
        if (!input.any { it in '\u0900'..'\u097F' }) return input
        val indep = mapOf(
            'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
            'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au"
        )
        val cons = mapOf(
            'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
            'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
            'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
            'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n", 'ऩ' to "n",
            'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
            'य' to "y", 'र' to "r", 'ऱ' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
            'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
            '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z",
            '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f", '\u095F' to "y"
        )
        val nuktaCons = mapOf('क' to "q", 'ख' to "kh", 'ग' to "gh", 'ज' to "z", 'ड' to "r", 'ढ' to "rh", 'फ' to "f")
        val matras = mapOf(
            'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u",
            'ृ' to "ri", 'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au"
        )
        val sb = StringBuilder()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            when {
                ch == '\u094D' || ch == '\u093C' -> i++
                ch == '\u0902' || ch == '\u0901' -> { sb.append('n'); i++ }
                ch == '\u0903' -> { sb.append('h'); i++ }
                indep.containsKey(ch) -> { sb.append(indep[ch]); i++ }
                cons.containsKey(ch) -> {
                    var base = cons[ch]!!
                    var nextIdx = i + 1
                    if (nextIdx < input.length && input[nextIdx] == '\u093C') {
                        base = nuktaCons[ch] ?: base
                        nextIdx++
                    }
                    if (nextIdx < input.length && input[nextIdx] == '\u094D') {
                        sb.append(base)
                        i = nextIdx + 1
                    } else if (nextIdx < input.length && matras.containsKey(input[nextIdx])) {
                        sb.append(base).append(matras[input[nextIdx]])
                        i = nextIdx + 1
                    } else {
                        val atWordEnd = nextIdx >= input.length || input[nextIdx] !in '\u0900'..'\u097F'
                        sb.append(base)
                        if (!atWordEnd) sb.append('a')
                        i = nextIdx
                    }
                }
                ch in '\u0966'..'\u096F' -> { sb.append((ch.code - 0x0966)); i++ }
                ch !in '\u0900'..'\u097F' -> { sb.append(ch); i++ }
                else -> i++
            }
        }
        return sb.toString().replace(WHITESPACE_RE, " ").trim()
    }

    fun normalize(text: String): String {
        val romanized = if (text.any { it in '\u0900'..'\u097F' }) {
            transliterateDevanagariToRoman(text)
        } else {
            text
        }
        return romanized.lowercase()
            .replace(NON_ALNUM_RE, " ")
            .replace(WHITESPACE_RE, " ")
            .trim()
    }

    fun tokenize(text: String): List<String> {
        return normalize(text)
            .split(" ")
            .filter { it.isNotBlank() }
    }

    /**
     * Hindi/Haryanvi/Punjabi/English romanization-tolerant phonetic normalizer.
     */
    fun normalizePhonetic(text: String): String {
        var s = normalize(text)
            .replace("ph", "f")
            .replace("bh", "b")
            .replace("kh", "k")
            .replace("gh", "g")
            .replace("dh", "d")
            .replace("th", "t")
            .replace("jh", "j")
            .replace("chh", "c")
            .replace("ch", "c")
            .replace("sh", "s")
            .replace("zh", "z")
            .replace("ck", "k")
            .replace("ee", "i")
            .replace("ii", "i")
            .replace("oo", "u")
            .replace("uu", "u")
            .replace("aa", "a")
            .replace("ou", "o")
            .replace("au", "o")
            .replace("ai", "e")
            .replace("ey", "e")
            .replace("v", "w")
            .replace("z", "j")
        s = DOUBLE_CHAR_RE.replace(s, "$1")
        // Drop silent trailing 'h' in transliterated words while keeping length >= 3
        return s.split(" ").joinToString(" ") { w ->
            if (w.length > 3 && w.endsWith("h")) w.dropLast(1) else w
        }.trim()
    }

    /**
     * Optimal String Alignment (Damerau-Levenshtein) where adjacent transposition costs 1.
     */
    fun damerauLevenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val n = a.length
        val m = b.length
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) dp[i][0] = i
        for (j in 0..m) dp[0][j] = j

        for (i in 1..n) {
            val ai = a[i - 1]
            for (j in 1..m) {
                val bj = b[j - 1]
                val cost = if (ai == bj) 0 else 1
                var best = min(min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && ai == b[j - 2] && a[i - 2] == bj) {
                    best = min(best, dp[i - 2][j - 2] + 1)
                }
                dp[i][j] = best
            }
        }
        return dp[n][m]
    }

    /**
     * Builds an L2-normalized sparse character tri-gram vector over both raw text & phonetic text
     * for spelling-resilient vector similarity.
     */
    fun buildCharTrigramVector(text: String): Map<String, Float> {
        val norm = normalize(text)
        if (norm.isBlank()) return emptyMap()
        val paddedRaw = "  $norm  "
        val paddedPhonetic = "  ${normalizePhonetic(norm)}  "
        val counts = HashMap<String, Float>(32)

        for (i in 0..(paddedRaw.length - 3)) {
            val gram = "r:" + paddedRaw.substring(i, i + 3)
            counts[gram] = (counts[gram] ?: 0f) + 1.0f
        }
        for (i in 0..(paddedPhonetic.length - 3)) {
            val gram = "p:" + paddedPhonetic.substring(i, i + 3)
            counts[gram] = (counts[gram] ?: 0f) + 0.65f
        }

        var sumSq = 0.0
        for (v in counts.values) sumSq += (v * v)
        val normFactor = sqrt(sumSq).toFloat()
        if (normFactor <= 0f) return emptyMap()
        counts.entries.forEach { entry -> entry.setValue(entry.value / normFactor) }
        return counts
    }

    fun sparseCosine(a: Map<String, Float>, b: Map<String, Float>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val (smaller, larger) = if (a.size <= b.size) a to b else b to a
        var dot = 0f
        for ((k, av) in smaller) {
            val bv = larger[k] ?: continue
            dot += av * bv
        }
        return dot.coerceIn(0f, 1f)
    }

    /**
     * Suggests a clean spell-corrected query if any input word closely matches known artist/song tokens.
     * Returns null when the input already looks clean or no high-confidence correction exists.
     */
    fun suggestCorrection(query: String, pool: List<Song>): String? {
        val clean = normalize(query)
        if (clean.length < 3) return null
        val qTokens = clean.split(" ").filter { it.isNotBlank() }
        if (qTokens.isEmpty()) return null

        // Build clean vocabulary words (artists + song titles + seed phrases)
        val vocabWords = LinkedHashSet<String>(512)
        ArtistCatalogRegistry.allArtists.forEach { reg ->
            tokenize(reg.name).forEach { if (it.length >= 3) vocabWords.add(it) }
            reg.aliases.forEach { alias -> tokenize(alias).forEach { if (it.length >= 3) vocabWords.add(it) } }
        }
        SEED_VOCABULARY.forEach { phrase ->
            tokenize(phrase).forEach { if (it.length >= 3) vocabWords.add(it) }
        }
        pool.take(300).forEach { song ->
            tokenize(song.title).forEach { if (it.length >= 3 && !COMMON_WORDS.contains(it)) vocabWords.add(it) }
            tokenize(song.artist).forEach { if (it.length >= 3) vocabWords.add(it) }
        }

        // First check whole multi-word phrase close to a full artist or seeded phrase
        val allFullArtists = ArtistCatalogRegistry.allArtists.map { it.name.lowercase() }
        val directFuzzyArtist = ArtistCatalogRegistry.findFuzzyArtist(clean)
        if (directFuzzyArtist != null && !clean.equals(directFuzzyArtist.name, ignoreCase = true) &&
            qTokens.size in 1..3 &&
            damerauLevenshtein(clean, directFuzzyArtist.name.lowercase()) in 1..3
        ) {
            return directFuzzyArtist.name
        }

        var changed = false
        val correctedTokens = qTokens.map { token ->
            if (token.length < 4 || vocabWords.contains(token) || allFullArtists.any { it.contains(token) }) {
                token
            } else {
                val maxDist = if (token.length >= 7) 2 else 1
                val tokenPhonetic = normalizePhonetic(token)
                var bestWord: String? = null
                var bestCost = Int.MAX_VALUE
                for (cand in vocabWords) {
                    if (kotlin.math.abs(cand.length - token.length) > 2) continue
                    val dist = damerauLevenshtein(token, cand)
                    val phoneticSame = tokenPhonetic.isNotBlank() && tokenPhonetic == normalizePhonetic(cand)
                    val effectiveDist = if (phoneticSame) min(dist, 1) else dist
                    if (effectiveDist <= maxDist && (effectiveDist < bestCost || (effectiveDist == bestCost && cand.startsWith(token.first())))) {
                        bestCost = effectiveDist
                        bestWord = cand
                    }
                }
                if (bestWord != null && bestWord != token) {
                    changed = true
                    bestWord
                } else {
                    token
                }
            }
        }
        return if (changed) correctedTokens.joinToString(" ") else null
    }

    /**
     * Executes full hybrid Elasticsearch BM25 + Damerau-Levenshtein Fuzzy + Phonetic +
     * Character Tri-Gram + SpotifyTwoTowerModel Vector + Lyrics search across the combined pool.
     */
    fun search(
        query: String,
        pool: List<Song>,
        limit: Int = 100
    ): ElasticVectorSearchResponse {
        val rawNorm = normalize(query)
        if (rawNorm.isBlank() || pool.isEmpty()) {
            return ElasticVectorSearchResponse(
                query = query,
                correctedQuery = null,
                primaryHits = emptyList(),
                lyricHits = emptyList(),
                fuzzyHits = emptyList(),
                relatedVectorSongs = emptyList()
            )
        }

        val uniquePool = pool.distinctBy { it.id }
        val correctedQuery = suggestCorrection(rawNorm, uniquePool)
        val qTokens = tokenize(rawNorm)
        val correctedTokens = if (correctedQuery != null) tokenize(correctedQuery) else emptyList()
        val effectiveTokens = (qTokens + correctedTokens).distinct()
        val qPhonetic = normalizePhonetic(rawNorm)
        val qVec = buildCharTrigramVector(if (correctedQuery != null) "$rawNorm $correctedQuery" else rawNorm)

        // Compute document frequencies across corpus for BM25 IDF weights
        val nDocs = uniquePool.size.coerceAtLeast(1)
        val docFreq = HashMap<String, Int>(effectiveTokens.size * 2)
        effectiveTokens.forEach { tok -> docFreq[tok] = 0 }
        for (song in uniquePool) {
            val combinedDoc = "${song.title} ${song.artist} ${song.album} ${song.lyrics}".lowercase()
            for (tok in effectiveTokens) {
                if (combinedDoc.contains(tok)) {
                    docFreq[tok] = (docFreq[tok] ?: 0) + 1
                }
            }
        }
        fun idf(term: String): Float {
            val df = docFreq[term] ?: 0
            return ln(1.0 + (nDocs - df + 0.5) / (df + 0.5)).toFloat().coerceAtLeast(0.5f)
        }

        val primaryHits = ArrayList<ElasticVectorHit>(uniquePool.size.coerceAtMost(120))
        val lyricHits = ArrayList<ElasticVectorHit>(32)
        val fuzzyHits = ArrayList<ElasticVectorHit>(40)

        for (song in uniquePool) {
            val hit = scoreSingleSong(
                song = song,
                rawNorm = rawNorm,
                qPhonetic = qPhonetic,
                qTokens = qTokens,
                correctedTokens = correctedTokens,
                qVec = qVec,
                idfFn = ::idf
            ) ?: continue

            primaryHits.add(hit)
            if (hit.lyricScore > 0f || hit.matchedSnippet != null) {
                lyricHits.add(hit)
            }
            if (hit.matchKind == SearchMatchKind.FUZZY_TYPO || hit.matchKind == SearchMatchKind.PHONETIC || hit.fuzzyScore >= 24f) {
                fuzzyHits.add(hit)
            }
        }

        val sortedPrimary = primaryHits.sortedByDescending { it.totalScore }.take(limit)
        val sortedLyrics = lyricHits.sortedByDescending { it.lyricScore * 2f + it.totalScore }.take(40)
        val sortedFuzzy = fuzzyHits.sortedByDescending { it.fuzzyScore + it.vectorScore * 40f + it.bm25Score }.take(40)

        // Related / Similar Sonic Tracks powered by 16-d SpotifyTwoTowerModel Vector + Trigram Cosine
        val topAnchorSongs = sortedPrimary.take(2).map { it.song }
        val topPrimaryIds = sortedPrimary.take(6).map { it.song.id }.toSet()
        val relatedVectorSongs = computeRelatedVectorSongs(
            anchorSongs = topAnchorSongs,
            queryVec = qVec,
            excludeIds = topPrimaryIds,
            pool = uniquePool,
            limit = 16
        )

        return ElasticVectorSearchResponse(
            query = query,
            correctedQuery = correctedQuery,
            primaryHits = sortedPrimary,
            lyricHits = sortedLyrics,
            fuzzyHits = sortedFuzzy,
            relatedVectorSongs = relatedVectorSongs
        )
    }

    private fun scoreSingleSong(
        song: Song,
        rawNorm: String,
        qPhonetic: String,
        qTokens: List<String>,
        correctedTokens: List<String>,
        qVec: Map<String, Float>,
        idfFn: (String) -> Float
    ): ElasticVectorHit? {
        val titleNorm = normalize(song.title)
        val artistNorm = normalize(song.artist)
        val albumNorm = normalize(song.album)
        val metaNorm = normalize("${song.genre} ${song.mood} ${song.language} ${song.subgenre}")
        val lyricsNorm = normalize(song.lyrics)

        val titleWords = tokenize(song.title)
        val artistWords = tokenize(song.artist)
        val lyricWords = if (lyricsNorm.isNotBlank()) lyricsNorm.split(" ").filter { it.length >= 2 } else emptyList()

        // 1. Multi-field BM25 score
        var bm25 = 0f
        if (titleNorm == rawNorm) bm25 += 130f
        else if (titleNorm.startsWith(rawNorm)) bm25 += 85f
        else if (titleNorm.contains(rawNorm)) bm25 += 62f

        if (artistNorm == rawNorm) bm25 += 115f
        else if (artistNorm.startsWith(rawNorm)) bm25 += 72f
        else if (artistNorm.contains(rawNorm)) bm25 += 48f

        if (albumNorm.contains(rawNorm)) bm25 += 28f
        if (metaNorm.contains(rawNorm)) bm25 += 18f

        fun bm25Field(tf: Float, docLen: Int, avgLen: Float = 4f): Float {
            if (tf <= 0f) return 0f
            val k1 = 1.2f
            val b = 0.75f
            return (tf * (k1 + 1f)) / (tf + k1 * (1f - b + b * (docLen.coerceAtLeast(1) / avgLen)))
        }

        val allMatchTokens = (qTokens + correctedTokens).distinct()
        var matchedTokenCount = 0
        for (tok in allMatchTokens) {
            val weight = if (tok in qTokens) 1.0f else 0.85f
            val termIdf = idfFn(tok)
            val titleTf = titleWords.count { it == tok || (tok.length >= 3 && it.startsWith(tok)) }.toFloat()
            val artistTf = artistWords.count { it == tok || (tok.length >= 3 && it.startsWith(tok)) }.toFloat()
            val albumTf = if (albumNorm.contains(tok)) 1f else 0f
            val metaTf = if (metaNorm.contains(tok)) 0.7f else 0f

            val termScore = (bm25Field(titleTf, titleWords.size, 3f) * 3.2f +
                bm25Field(artistTf, artistWords.size, 2.5f) * 2.4f +
                albumTf * 1.1f +
                metaTf * 0.7f) * termIdf * 14f * weight
            if (termScore > 0f) {
                matchedTokenCount++
                bm25 += termScore
            }
        }
        if (qTokens.size > 1 && matchedTokenCount >= qTokens.size) {
            bm25 += 26f
        }

        // 2. Damerau-Levenshtein Fuzzy + Phonetic Transliteration Matching
        var fuzzyScore = 0f
        var phoneticMatched = false
        val titlePhonetic = normalizePhonetic(titleNorm)
        val artistPhonetic = normalizePhonetic(artistNorm)

        if (qPhonetic.length >= 3 && (titlePhonetic.contains(qPhonetic) || artistPhonetic.contains(qPhonetic))) {
            fuzzyScore += 55f
            phoneticMatched = true
        }

        val candidateWords = (titleWords + artistWords).distinct()
        for (qt in qTokens) {
            if (qt.length < 3) continue
            val qtPhonetic = normalizePhonetic(qt)
            val maxAllowed = if (qt.length >= 7) 2 else 1
            var bestWordSim = 0f
            for (cw in candidateWords) {
                if (cw == qt) continue
                if (kotlin.math.abs(cw.length - qt.length) > 2) continue
                val dist = damerauLevenshtein(qt, cw)
                val samePhonetic = qtPhonetic.length >= 3 && qtPhonetic == normalizePhonetic(cw)
                if (samePhonetic) {
                    bestWordSim = maxOf(bestWordSim, 36f)
                    phoneticMatched = true
                } else if (dist <= maxAllowed) {
                    val sim = (1f - dist.toFloat() / maxOf(qt.length, cw.length).coerceAtLeast(1)) * 34f
                    bestWordSim = maxOf(bestWordSim, sim)
                }
            }
            fuzzyScore += bestWordSim
        }

        // 3. Lyrics Search Score + Matching Snippet Extraction
        var lyricScore = 0f
        var matchedSnippet: String? = null
        if (song.lyrics.isNotBlank()) {
            val isGenericStub = lyricsNorm.startsWith("trending chart track") ||
                lyricsNorm.startsWith("lyrics not yet embedded")
            val lyricMultiplier = if (isGenericStub) 0.2f else 1.0f

            if (rawNorm.length >= 5 && lyricsNorm.contains(rawNorm)) {
                lyricScore += 95f * lyricMultiplier
                matchedSnippet = extractMatchedLyricSnippet(song.lyrics, qTokens)
            } else if (qPhonetic.length >= 5 && normalizePhonetic(lyricsNorm).contains(qPhonetic)) {
                lyricScore += 70f * lyricMultiplier
                matchedSnippet = extractMatchedLyricSnippet(song.lyrics, qTokens)
                phoneticMatched = true
            } else if (lyricWords.isNotEmpty()) {
                val matchedLyricTokens = qTokens.filter { qt ->
                    qt.length >= 3 && !COMMON_WORDS.contains(qt) &&
                        lyricWords.any { lw ->
                            lw == qt || lw.startsWith(qt) ||
                                (qt.length >= 5 && damerauLevenshtein(qt, lw) <= 1)
                        }
                }
                if (matchedLyricTokens.isNotEmpty()) {
                    val ratio = matchedLyricTokens.size.toFloat() / qTokens.size.coerceAtLeast(1)
                    if (matchedLyricTokens.size >= 2 || (qTokens.size == 1 && ratio >= 1f)) {
                        lyricScore += (38f * ratio + matchedLyricTokens.size * 10f) * lyricMultiplier
                        matchedSnippet = extractMatchedLyricSnippet(song.lyrics, matchedLyricTokens)
                    }
                }
            }
        }

        // 4. Sparse Character Tri-Gram Vector Cosine Similarity
        val docVec = buildCharTrigramVector("${song.title} ${song.artist} ${song.album} ${song.genre}")
        val vectorScore = sparseCosine(qVec, docVec)
        val vectorContribution = if (vectorScore >= 0.22f) vectorScore * 55f else 0f

        val totalScore = bm25 + fuzzyScore + lyricScore + vectorContribution
        if (totalScore < 14f) return null

        val kind = when {
            titleNorm == rawNorm || artistNorm == rawNorm -> SearchMatchKind.EXACT
            lyricScore >= bm25 && lyricScore >= fuzzyScore && matchedSnippet != null -> SearchMatchKind.LYRICS
            bm25 >= 24f -> SearchMatchKind.ELASTIC_BM25
            fuzzyScore >= 24f -> if (phoneticMatched) SearchMatchKind.PHONETIC else SearchMatchKind.FUZZY_TYPO
            lyricScore > 0f -> SearchMatchKind.LYRICS
            else -> SearchMatchKind.VECTOR_SEMANTIC
        }

        return ElasticVectorHit(
            song = song,
            totalScore = totalScore,
            bm25Score = bm25,
            vectorScore = vectorScore,
            fuzzyScore = fuzzyScore,
            lyricScore = lyricScore,
            matchKind = kind,
            matchedSnippet = matchedSnippet
        )
    }

    private fun extractMatchedLyricSnippet(rawLyrics: String, tokens: List<String>): String? {
        val cleanTokens = tokens.map { it.lowercase() }.filter { it.length >= 2 }
        if (cleanTokens.isEmpty()) return null
        val lines = rawLyrics.split('\n', '|', ';')
            .map { it.replace(Regex("\\[\\d{1,2}:\\d{2}(?:\\.\\d{1,3})?]"), "").trim() }
            .filter { it.isNotBlank() }

        val bestLine = lines.maxByOrNull { line ->
            val lower = line.lowercase()
            cleanTokens.count { lower.contains(it) }
        }
        val chosen = bestLine?.takeIf { line ->
            val lower = line.lowercase()
            cleanTokens.any { lower.contains(it) }
        } ?: rawLyrics.take(80).trim()

        return if (chosen.length > 76) chosen.take(73).trimEnd() + "..." else chosen
    }

    /**
     * Computes top related / nearby songs using 16-d SpotifyTwoTowerModel dense sonic vector
     * + artist co-listening neighbors + sparse tri-gram similarity.
     */
    private fun computeRelatedVectorSongs(
        anchorSongs: List<Song>,
        queryVec: Map<String, Float>,
        excludeIds: Set<String>,
        pool: List<Song>,
        limit: Int
    ): List<ElasticVectorHit> {
        if (anchorSongs.isEmpty()) return emptyList()
        val primaryAnchor = anchorSongs.first()
        val anchorVec = SpotifyTwoTowerModel.encodeItemEmbedding(primaryAnchor)
        val anchorTrigrams = buildCharTrigramVector("${primaryAnchor.title} ${primaryAnchor.artist} ${primaryAnchor.genre} ${primaryAnchor.mood}")
        val coNeighbors = SpotifyTwoTowerModel.getCoListeningNeighbors(primaryAnchor.artist)
            .map { it.lowercase() }
            .toSet()

        return pool.asSequence()
            .filter { !excludeIds.contains(it.id) && it.id != primaryAnchor.id }
            .map { cand ->
                val candVec = SpotifyTwoTowerModel.encodeItemEmbedding(cand)
                val denseCosine = SpotifyTwoTowerModel.cosineDot(anchorVec, candVec).toFloat().coerceIn(0f, 1f)
                val trigramSim = maxOf(
                    sparseCosine(anchorTrigrams, buildCharTrigramVector("${cand.title} ${cand.artist} ${cand.genre}")),
                    sparseCosine(queryVec, buildCharTrigramVector("${cand.title} ${cand.artist}"))
                )
                val candArtistLower = cand.artist.lowercase()
                val sameArtist = primaryAnchor.artist.isNotBlank() &&
                    (candArtistLower.contains(primaryAnchor.artist.lowercase()) ||
                        primaryAnchor.artist.lowercase().contains(candArtistLower))
                val neighborBonus = if (coNeighbors.any { candArtistLower.contains(it) }) 0.16f else 0f
                val moodLangBonus = (if (cand.mood.equals(primaryAnchor.mood, ignoreCase = true) && cand.mood.isNotBlank()) 0.08f else 0f) +
                    (if (cand.language.equals(primaryAnchor.language, ignoreCase = true) && cand.language.isNotBlank()) 0.06f else 0f)
                val artistBonus = if (sameArtist) 0.12f else 0f

                val combinedVectorSim = (denseCosine * 0.65f + trigramSim * 0.20f + neighborBonus + moodLangBonus + artistBonus)
                    .coerceIn(0f, 1f)

                ElasticVectorHit(
                    song = cand,
                    totalScore = combinedVectorSim * 100f,
                    bm25Score = 0f,
                    vectorScore = combinedVectorSim,
                    fuzzyScore = 0f,
                    lyricScore = 0f,
                    matchKind = SearchMatchKind.VECTOR_SEMANTIC,
                    matchedSnippet = "Vector match ${(combinedVectorSim * 100).toInt()}% • Similar to ${primaryAnchor.title}"
                )
            }
            .filter { it.vectorScore >= 0.42f }
            .sortedByDescending { it.vectorScore }
            .take(limit)
            .toList()
    }
}
