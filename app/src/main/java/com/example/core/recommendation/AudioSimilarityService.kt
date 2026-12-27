package com.example.core.recommendation

import com.example.core.model.Song
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Audio Feature & Content Similarity Engine.
 *
 * Uses Cosine Similarity across real audio feature dimensions (BPM, energy,
 * danceability, acousticness, instrumentalness, valence, loudness) ONLY when
 * genuinely present on the track metadata/DSP cache. Never invents fake audio
 * measurements; falls back cleanly to metadata, cluster, title/vocal, and duration
 * cues when DSP features are unavailable.
 */
object AudioSimilarityService {

    data class SimilarityResult(
        val combinedSimilarity: Double, // [0.0 .. 1.0]
        val usedRealAudioFeatures: Boolean
    )

    fun computeSimilarity(candidate: Song, baseSong: Song): SimilarityResult {
        val baseVec = extractAvailableAudioVector(baseSong)
        val candVec = extractAvailableAudioVector(candidate)

        val audioSim: Double?
        val usedRealAudio: Boolean
        if (baseVec != null && candVec != null) {
            val cosine = cosineSimilarity(baseVec, candVec)
            val tempoSim = computeTempoCompatibility(baseSong.bpm, candidate.bpm)
            audioSim = if (tempoSim != null) {
                (cosine * 0.75 + tempoSim * 0.25).coerceIn(0.0, 1.0)
            } else {
                cosine.coerceIn(0.0, 1.0)
            }
            usedRealAudio = true
        } else {
            audioSim = null
            usedRealAudio = false
        }

        val metadataSim = computeMetadataContentSimilarity(candidate, baseSong)

        val combined = if (audioSim != null) {
            (audioSim * 0.65 + metadataSim * 0.35).coerceIn(0.0, 1.0)
        } else {
            metadataSim.coerceIn(0.0, 1.0)
        }

        return SimilarityResult(
            combinedSimilarity = combined,
            usedRealAudioFeatures = usedRealAudio
        )
    }

    /**
     * Extracts normalized audio feature vector only from genuinely populated fields.
     * Returns null if fewer than 3 real audio features are present.
     */
    private fun extractAvailableAudioVector(song: Song): DoubleArray? {
        val values = mutableListOf<Double>()
        var presentCount = 0

        song.energy?.let { values.add(it.toDouble().coerceIn(0.0, 1.0)); presentCount++ } ?: values.add(0.0)
        song.danceability?.let { values.add(it.toDouble().coerceIn(0.0, 1.0)); presentCount++ } ?: values.add(0.0)
        song.acousticness?.let { values.add(it.toDouble().coerceIn(0.0, 1.0)); presentCount++ } ?: values.add(0.0)
        song.instrumentalness?.let { values.add(it.toDouble().coerceIn(0.0, 1.0)); presentCount++ } ?: values.add(0.0)
        song.valence?.let { values.add(it.toDouble().coerceIn(0.0, 1.0)); presentCount++ } ?: values.add(0.0)
        song.loudnessDb?.let {
            // Normalize [-60 dB .. 0 dB] -> [0.0 .. 1.0]
            val normLoudness = ((it + 60f) / 60f).toDouble().coerceIn(0.0, 1.0)
            values.add(normLoudness)
            presentCount++
        } ?: values.add(0.0)

        return if (presentCount >= 3) values.toDoubleArray() else null
    }

    /**
     * Computes tempo proximity including half-time (0.5x) and double-time (2.0x) rhythm affinity.
     */
    fun computeTempoCompatibility(bpm1: Float?, bpm2: Float?): Double? {
        if (bpm1 == null || bpm2 == null || bpm1 <= 0f || bpm2 <= 0f) return null
        val diffDirect = abs(bpm1 - bpm2).toDouble()
        val diffDouble = abs(bpm1 * 2f - bpm2).toDouble()
        val diffHalf = abs(bpm1 * 0.5f - bpm2).toDouble()
        val effectiveDiff = minOf(diffDirect, diffDouble, diffHalf)
        return exp(-effectiveDiff / 25.0).coerceIn(0.0, 1.0)
    }

    fun cosineSimilarity(a: DoubleArray, b: DoubleArray): Double {
        if (a.size != b.size || a.isEmpty()) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom > 1e-9) (dot / denom).coerceIn(0.0, 1.0) else 0.0
    }

    /**
     * Metadata & Musical Context Similarity:
     * Combines sonic cluster matching, subgenre/genre token Jaccard overlap,
     * vocal style similarity, era proximity, and duration curve.
     */
    fun computeMetadataContentSimilarity(candidate: Song, baseSong: Song): Double {
        var score = 0.0

        // 1. Sonic cluster affinity (0.30)
        val baseCluster = SmartRecommendationEngine.findMatchingCluster(baseSong)
        val candCluster = SmartRecommendationEngine.findMatchingCluster(candidate)
        if (baseCluster != null && candCluster != null && baseCluster.name == candCluster.name) {
            score += 0.30
        }

        // 2. Tokenized Genre & Subgenre Jaccard Similarity (0.25)
        val baseGenreTokens = tokenize("${baseSong.genre} ${baseSong.subgenre}")
        val candGenreTokens = tokenize("${candidate.genre} ${candidate.subgenre}")
        val genreJaccard = jaccardSimilarity(baseGenreTokens, candGenreTokens)
        score += genreJaccard * 0.25

        // 3. Collaborative Artist Overlap (supports multi-artist collaborations like "Arijit Singh & Pritam") (0.20)
        val baseArtists = tokenizeArtists(baseSong.artist)
        val candArtists = tokenizeArtists(candidate.artist)
        val artistOverlap = jaccardSimilarity(baseArtists, candArtists)
        score += artistOverlap * 0.20

        // 4. Vocal style / Album / Release era proximity (0.10)
        if (baseSong.vocalStyle.isNotBlank() && candidate.vocalStyle.equals(baseSong.vocalStyle, ignoreCase = true)) {
            score += 0.05
        }
        if (baseSong.releaseYear != null && candidate.releaseYear != null) {
            val yearDiff = abs(baseSong.releaseYear - candidate.releaseYear)
            if (yearDiff <= 5) score += 0.05
        } else if (baseSong.album.isNotBlank() && baseSong.album.equals(candidate.album, ignoreCase = true)) {
            score += 0.05
        }

        // 5. Smooth Track Duration Similarity Curve (0.15)
        if (baseSong.durationMs > 0 && candidate.durationMs > 0) {
            val diffSec = abs(baseSong.durationMs - candidate.durationMs) / 1000.0
            score += exp(-diffSec / 90.0) * 0.15
        } else {
            score += 0.05
        }

        return score.coerceIn(0.0, 1.0)
    }

    fun tokenizeArtists(artistString: String): Set<String> {
        val cleaned = artistString.lowercase()
            .replace("(", " , ")
            .replace(")", " ")
        return cleaned
            .split(Regex("[,&/]|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bwith\\b|\\band\\b|\\s+x\\s+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in setOf("various artists", "unknown", "unknown artist") }
            .toSet()
    }

    /**
     * Normalizes a track title into a canonical base form so re-uploads, "(From ...)",
     * "(Lofi Mix)", "(Slowed & Reverb)", "(Unplugged)", and remixes of the same song deduplicate.
     */
    fun normalizeBaseTitle(title: String): String {
        val lowered = title.lowercase().trim()
        val stripped = lowered
            .replace(Regex("\\((from|feat|ft|lofi|lo-fi|slowed|reverb|sped up|unplugged|acoustic|reprise|remix|version|live|extended|radio|8d)[^)]*\\)"), "")
            .replace(Regex("\\[(from|feat|ft|lofi|lo-fi|slowed|reverb|sped up|unplugged|acoustic|reprise|remix|version|live)[^\\]]*\\]"), "")
            .substringBefore(" - from ")
            .substringBefore(" - unplugged")
            .substringBefore(" - lofi")
            .substringBefore(" - slowed")
            .substringBefore(" - remix")
            .replace(Regex("[^a-z0-9]"), "")
        return stripped.ifBlank { lowered.replace(Regex("[^a-z0-9]"), "") }
    }

    /**
     * Detects low-fidelity re-uploads/edits (8D, Slowed+Reverb, Sped Up, Ringtone, Karaoke, Mashup)
     * that should be penalized unless the user explicitly seeded a similar edit.
     */
    fun isLowQualityRemixOrEdit(song: Song): Boolean {
        val text = "${song.title} ${song.subgenre}".lowercase()
        return text.contains("slowed") ||
            text.contains("reverb") ||
            text.contains("sped up") ||
            text.contains("8d audio") ||
            text.contains("ringtone") ||
            text.contains("karaoke") ||
            text.contains("mashup") ||
            text.contains("lofi flip")
    }

    private fun tokenize(text: String): Set<String> {
        return text.lowercase()
            .split(Regex("[\\s/,&|-]+"))
            .map { it.trim() }
            .filter { it.length >= 2 && it !in setOf("songs", "music", "hits", "the") }
            .toSet()
    }

    fun jaccardSimilarity(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.intersect(b).size
        val union = a.union(b).size
        return if (union > 0) intersection.toDouble() / union.toDouble() else 0.0
    }
}
