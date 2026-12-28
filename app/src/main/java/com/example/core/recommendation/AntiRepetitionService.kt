package com.example.core.recommendation

import com.example.core.model.Song

/**
 * Smart Anti-Repetition Service.
 *
 * Maintains cooldown tracking across:
 * - Last 10 / 20 / 50 played songs (persistent cross-session, never reset by searches or playlists)
 * - Active upcoming queue (prevents duplicate song IDs)
 * - Recently played artists (prevents back-to-back same artist unless Artist Radio or tiny catalog)
 * - Recently played albums (prevents consecutive same-album flooding)
 *
 * Gracefully relaxes cooldown constraints across 4 tiers when the eligible catalog is small
 * so playback and recommendations never stall with an empty queue.
 */
object AntiRepetitionService {

    enum class RelaxationTier {
        STRICT_50,       // Exclude last 50 songs, queue duplicates, last 2 artists, last 3 albums
        MODERATE_20,     // Exclude last 20 songs, queue duplicates, immediate previous artist
        RELAXED_5,       // Exclude last 5 songs & immediate previous song, queue duplicates
        EMERGENCY_STALE  // Tiny catalog (<5 songs): exclude current song only (or allow replay by staleness)
    }

    data class CooldownFilterResult(
        val eligibleSongs: List<Song>,
        val appliedTier: RelaxationTier
    )

    /**
     * Filters candidates with progressive cooldown relaxation so small catalogs never produce empty lists.
     */
    fun filterEligibleCandidates(
        candidates: List<Song>,
        currentSongId: String?,
        context: RecommendationContext,
        minDesiredCount: Int = 5
    ): CooldownFilterResult {
        val availableCandidates = candidates
            .filter { it.isAvailable && it.contentUri.isNotBlank() }
            .sortedBy { if (AudioSimilarityService.isLowQualityRemixOrEdit(it)) 1 else 0 }
            .distinctBy { it.id }

        if (availableCandidates.isEmpty()) {
            return CooldownFilterResult(emptyList(), RelaxationTier.EMERGENCY_STALE)
        }

        // Deduplicate alternate re-uploads / mixes of the exact same song title when enough unique tracks remain
        val distinctTitleTracks = availableCandidates.distinctBy { s ->
            val baseTitle = AudioSimilarityService.normalizeBaseTitle(s.title)
            val primaryArtist = AudioSimilarityService.tokenizeArtists(s.artist).firstOrNull() ?: s.artist.lowercase().trim()
            if (baseTitle.length >= 3) "${baseTitle}_$primaryArtist" else s.id
        }
        val titleDeduped = if (distinctTitleTracks.size >= minDesiredCount) {
            distinctTitleTracks
        } else {
            availableCandidates
        }

        val dislikedIds = context.userProfile?.dislikedSongIds ?: emptySet()
        val nonDisliked = titleDeduped.filter { !dislikedIds.contains(it.id) }
            .ifEmpty { availableCandidates }

        val recent50 = context.recentHistory50Ids.take(context.cooldownConfig.strictHistoryWindow).toSet()
        val recent20 = context.recentHistory50Ids.take(context.cooldownConfig.strongPenaltyWindow).toSet()
        val recent10 = context.recentHistory50Ids.take(context.cooldownConfig.moderateHistoryWindow).toSet()
        val recent5 = context.recentHistory50Ids.take(5).toSet()
        val queueIds = context.upcomingQueueIds

        val recentBaseTitles = buildSet {
            context.currentSong?.let {
                AudioSimilarityService.normalizeBaseTitle(it.title).takeIf { t -> t.length >= 3 }?.let(::add)
            }
            context.sessionHistory.takeLast(15).forEach { s ->
                AudioSimilarityService.normalizeBaseTitle(s.title).takeIf { t -> t.length >= 3 }?.let(::add)
            }
            availableCandidates.forEach { s ->
                if (s.id in recent20 || s.id in queueIds) {
                    AudioSimilarityService.normalizeBaseTitle(s.title).takeIf { t -> t.length >= 3 }?.let(::add)
                }
            }
        }

        val recentSessionArtists = if (context.radioMode == RadioMode.ARTIST_RADIO) {
            emptySet() // Explicit Artist Radio allows consecutive tracks by that artist
        } else {
            context.recentArtistNames.take(context.cooldownConfig.artistCooldownTracks)
                .map { it.lowercase().trim() }
                .filter { it.isNotBlank() }
                .toSet()
        }

        val immediatePrevArtist = if (context.radioMode == RadioMode.ARTIST_RADIO) {
            ""
        } else {
            context.currentSong?.artist?.lowercase()?.trim().orEmpty()
        }

        val recentAlbums = context.recentAlbumNames.take(context.cooldownConfig.albumCooldownTracks)
            .map { it.lowercase().trim() }
            .filter { it.isNotBlank() && it != "swarix music" && it != "local music" }
            .toSet()

        // Tier 1: Strict 50-song window + queue & base-title dedup + artist & album cooldowns
        val strict = nonDisliked.filter { song ->
            val baseTitle = AudioSimilarityService.normalizeBaseTitle(song.title)
            song.id != currentSongId &&
                !queueIds.contains(song.id) &&
                !recent50.contains(song.id) &&
                !recentBaseTitles.contains(baseTitle) &&
                !recentSessionArtists.contains(song.artist.lowercase().trim()) &&
                !recentAlbums.contains(song.album.lowercase().trim())
        }
        if (strict.size >= minDesiredCount) {
            return CooldownFilterResult(strict, RelaxationTier.STRICT_50)
        }

        // Tier 2: Moderate 20-song window + immediate artist cooldown + base-title & queue dedup
        val moderate = nonDisliked.filter { song ->
            val baseTitle = AudioSimilarityService.normalizeBaseTitle(song.title)
            song.id != currentSongId &&
                !queueIds.contains(song.id) &&
                !recent20.contains(song.id) &&
                !recentBaseTitles.contains(baseTitle) &&
                (immediatePrevArtist.isBlank() || !song.artist.lowercase().trim().equals(immediatePrevArtist, ignoreCase = true))
        }
        if (moderate.size >= minDesiredCount || (strict.isEmpty() && moderate.isNotEmpty())) {
            val combined = (strict + moderate).distinctBy { it.id }
            return CooldownFilterResult(combined, RelaxationTier.MODERATE_20)
        }

        // Tier 3: Relaxed 5-song window + queue dedup (for small catalogs)
        val relaxed = nonDisliked.filter { song ->
            song.id != currentSongId &&
                !queueIds.contains(song.id) &&
                !recent5.contains(song.id)
        }
        if (relaxed.isNotEmpty()) {
            val combined = (strict + moderate + relaxed).distinctBy { it.id }
            return CooldownFilterResult(combined, RelaxationTier.RELAXED_5)
        }

        // Tier 4: Emergency fallback for tiny catalogs (< 5 tracks) - order by staleness (longest ago first)
        val recencyIndexMap = context.recentHistory50Ids.withIndex().associate { it.value to it.index }
        val nonCurrent = nonDisliked.filter { it.id != currentSongId }
        val staleOrdered = (nonCurrent.ifEmpty { nonDisliked })
            .sortedByDescending { recencyIndexMap[it.id] ?: Int.MAX_VALUE }

        return CooldownFilterResult(staleOrdered, RelaxationTier.EMERGENCY_STALE)
    }

    /**
     * Computes a smooth repetition penalty [0.0 .. 1.0+] for candidate scoring.
     * Even when cooldowns are relaxed due to a small catalog, recently played songs
     * receive a graduated penalty proportional to how recently they were played.
     */
    fun computeRepetitionPenalty(candidate: Song, context: RecommendationContext): Double {
        var penalty = 0.0
        val recentIds = context.recentHistory50Ids
        val idxInRecent = recentIds.indexOf(candidate.id)

        if (idxInRecent != -1) {
            penalty += when {
                idxInRecent < 10 -> 0.85 // Last 10 songs: very strong penalty
                idxInRecent < 20 -> 0.65 // Last 20 songs: strong penalty
                idxInRecent < 50 -> 0.35 // Last 50 songs: moderate penalty
                else -> 0.0
            }
        }

        if (context.sessionHistory.takeLast(10).any { it.id == candidate.id }) {
            penalty += 0.55
        }

        if (context.upcomingQueueIds.contains(candidate.id)) {
            penalty += 1.0 // Never recommend already queued songs
        }

        val currentBase = context.currentSong?.let { AudioSimilarityService.normalizeBaseTitle(it.title) }
        val candBase = AudioSimilarityService.normalizeBaseTitle(candidate.title)
        if (!currentBase.isNullOrBlank() && candBase.length >= 3 && candBase == currentBase) {
            penalty += 0.90 // Avoid queueing remix/unplugged clone immediately after original
        }

        // Artist consecutive cooldown penalty (unless explicit Artist Radio)
        if (context.radioMode != RadioMode.ARTIST_RADIO) {
            val candArtist = candidate.artist.lowercase().trim()
            val artistIndex = context.recentArtistNames.indexOfFirst { it.lowercase().trim() == candArtist }
            if (artistIndex != -1 && artistIndex < context.cooldownConfig.artistCooldownTracks) {
                penalty += 0.25
            }
        }

        // Album repetition penalty
        val candAlbum = candidate.album.lowercase().trim()
        if (candAlbum.isNotBlank() && candAlbum != "swarix music") {
            val albumIndex = context.recentAlbumNames.indexOfFirst { it.lowercase().trim() == candAlbum }
            if (albumIndex != -1 && albumIndex < context.cooldownConfig.albumCooldownTracks) {
                penalty += 0.12
            }
        }

        return penalty
    }
}
