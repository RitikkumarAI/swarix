package com.example.search

import androidx.test.core.app.ApplicationProvider
import com.example.core.catalog.ArtistCatalogRegistry
import com.example.core.model.Song
import com.example.core.search.SearchMatchKind
import com.example.core.search.SwarixElasticVectorSearchEngine
import com.example.core.smartplaylist.SmartPlaylistGenerator
import com.example.data.preferences.SwarixPreferences
import com.example.data.remote.JioSaavnService
import com.example.playback.PlayerManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SwarixAutomixAndElasticSearchTest {

    private val samplePool = listOf(
        Song(
            id = "s_kesariya",
            title = "Kesariya",
            artist = "Arijit Singh, Pritam",
            album = "Brahmastra",
            durationMs = 268_000L,
            contentUri = "https://cdn.example/kesariya_320.mp4",
            artworkUri = "https://img.example/kesariya.jpg",
            genre = "Bollywood Romance",
            mood = "Romance",
            lyrics = "Mujhko itna bataye koi\nKaise tujhse dil na lagaye koi\nKesariya tera ishq hai piya",
            language = "Hindi",
            playCount = 12,
            isFavorite = true
        ),
        Song(
            id = "s_apna_bana_le",
            title = "Apna Bana Le",
            artist = "Arijit Singh, Sachin-Jigar",
            album = "Bhediya",
            durationMs = 261_000L,
            contentUri = "https://cdn.example/apna_bana_le_320.mp4",
            artworkUri = "https://img.example/apna.jpg",
            genre = "Bollywood Romance",
            mood = "Romance",
            lyrics = "Tu mera koi na hoke bhi kuch laage\nKiya re jo bhi tune kaise kiya re",
            language = "Hindi",
            playCount = 1
        ),
        Song(
            id = "s_tum_hi_ho",
            title = "Tum Hi Ho",
            artist = "Arijit Singh, Mithoon",
            album = "Aashiqui 2",
            durationMs = 262_000L,
            contentUri = "https://cdn.example/tum_hi_ho_320.mp4",
            artworkUri = "https://img.example/tum.jpg",
            genre = "Bollywood Romance",
            mood = "Sad",
            lyrics = "Hum tere bin ab reh nahi sakte\nTere bina kya wajood mera",
            language = "Hindi",
            playCount = 0
        ),
        Song(
            id = "s_shayad",
            title = "Shayad",
            artist = "Arijit Singh, Pritam",
            album = "Love Aaj Kal",
            durationMs = 247_000L,
            contentUri = "https://cdn.example/shayad_320.mp4",
            artworkUri = "https://img.example/shayad.jpg",
            genre = "Bollywood Romance",
            mood = "Romance",
            lyrics = "Jo tum na ho rahenge hum nahi",
            language = "Hindi",
            playCount = 0
        ),
        Song(
            id = "s_balam_thanedar",
            title = "Balam Thanedar",
            artist = "Pranjal Dahiya, Dhanda Nyoliwala",
            album = "Haryanvi Hits",
            durationMs = 205_000L,
            contentUri = "https://cdn.example/balam_320.mp4",
            artworkUri = "https://img.example/balam.jpg",
            genre = "Haryanvi Pop",
            mood = "Party",
            lyrics = "Mera balam thanedar chalave gypsy",
            language = "Haryanvi",
            playCount = 2
        ),
        Song(
            id = "s_mard",
            title = "Mard",
            artist = "Masoom Sharma",
            album = "Haryanvi Swag",
            durationMs = 198_000L,
            contentUri = "https://cdn.example/mard_320.mp4",
            artworkUri = "https://img.example/mard.jpg",
            genre = "Haryanvi Folk",
            mood = "Workout",
            lyrics = "Yaari me koi gaddari na hoti",
            language = "Haryanvi",
            playCount = 0
        )
    )

    @Test
    fun elasticVectorSearch_handlesTypoAndSuggestsCorrection() {
        val response = SwarixElasticVectorSearchEngine.search("kseriya", samplePool)
        assertTrue(response.primaryHits.isNotEmpty())
        assertEquals("s_kesariya", response.primaryHits.first().song.id)
        assertNotNull(response.correctedQuery)
        assertTrue(response.correctedQuery!!.contains("kesariya", ignoreCase = true))

        val phoneticResp = SwarixElasticVectorSearchEngine.search("tumhee hoo", samplePool)
        assertTrue(phoneticResp.primaryHits.any { it.song.id == "s_tum_hi_ho" })
    }

    @Test
    fun elasticVectorSearch_findsSongsByLyricLinesWithSnippet() {
        val response = SwarixElasticVectorSearchEngine.search(
            query = "tu mera koi na hoke bhi kuch laage",
            pool = samplePool
        )
        assertTrue(response.lyricHits.isNotEmpty())
        val topLyricHit = response.lyricHits.first()
        assertEquals("s_apna_bana_le", topLyricHit.song.id)
        assertEquals(SearchMatchKind.LYRICS, topLyricHit.matchKind)
        assertNotNull(topLyricHit.matchedSnippet)
        assertTrue(topLyricHit.matchedSnippet!!.contains("hoke bhi", ignoreCase = true))
    }

    @Test
    fun elasticVectorSearch_returnsRelatedVectorSongsForSimilarVibe() {
        val response = SwarixElasticVectorSearchEngine.search("kesariya", samplePool)
        assertTrue(
            "Expected related vector recommendations for Bollywood Romance anchor",
            response.relatedVectorSongs.isNotEmpty()
        )
        assertTrue(response.relatedVectorSongs.none { it.song.id == "s_kesariya" })
    }

    @Test
    fun artistCatalog_resolvesFuzzyBollywoodAndHaryanviSingers() {
        val masoom = ArtistCatalogRegistry.findExactOrCloseArtist("masom shrma")
        assertEquals("Masoom Sharma", masoom?.name)

        val gulzaar = ArtistCatalogRegistry.findExactOrCloseArtist("gulzar chaniwala")
        assertEquals("Gulzaar Chhaniwala", gulzaar?.name)

        val pranjal = ArtistCatalogRegistry.findExactOrCloseArtist("pranjal dahiya")
        assertEquals("Pranjal Dahiya", pranjal?.name)

        val kishore = ArtistCatalogRegistry.findExactOrCloseArtist("kishor kumar")
        assertEquals("Kishore Kumar", kishore?.name)
    }

    @Test
    fun lrclibParser_parsesSyncedTimestampsAndDeduplicates() {
        val fakeJson = """
            [
              {
                "id": 1,
                "trackName": "Apna Bana Le",
                "artistName": "Arijit Singh, Sachin-Jigar",
                "albumName": "Bhediya",
                "duration": 261.0,
                "syncedLyrics": "[00:12.40] Tu mera koi na hoke bhi kuch laage\n[00:18.10] Kiya re jo bhi tune",
                "plainLyrics": "Tu mera koi na hoke bhi kuch laage"
              },
              {
                "id": 2,
                "trackName": "Apna Bana Le",
                "artistName": "Arijit Singh",
                "albumName": "Bhediya",
                "duration": 261.0,
                "syncedLyrics": "[00:12.40] Tu mera koi na hoke bhi kuch laage",
                "plainLyrics": "Tu mera koi na hoke bhi kuch laage"
              }
            ]
        """.trimIndent()

        val matches = JioSaavnService.parseLrclibResults(fakeJson, "tu mera koi na hoke bhi kuch laage")
        assertEquals(1, matches.size)
        val first = matches.first()
        assertEquals("Apna Bana Le", first.trackName)
        assertFalse(first.matchedSnippet.contains("[00:"))
        assertTrue(first.matchedSnippet.contains("Tu mera koi na hoke bhi kuch laage"))
    }

    @Test
    fun smartPlaylistGenerator_includesDiscoverWeeklyFreshMix() {
        val mixes = SmartPlaylistGenerator.generateDailyMixes(
            allSongs = samplePool,
            recentlyPlayed = listOf(samplePool.first()),
            favoriteSongs = listOf(samplePool.first()),
            preferredMoods = setOf("Romance", "Party")
        )
        assertTrue(mixes.isNotEmpty())
        assertTrue(mixes.any { it.title == "Discover Weekly" })
    }

    @Test
    fun playerManager_appleAutomixToggleAndDefaultsWorkCleanly() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()

        assertFalse("Legacy destructive crossfade remains OFF by default", SwarixPreferences.DEFAULT_CROSSFADE_ENABLED)
        assertEquals(5, SwarixPreferences.DEFAULT_CROSSFADE_SECONDS)
        assertTrue("Seamless Track Sync defaults ON", SwarixPreferences.DEFAULT_APPLE_AUTOMIX_ENABLED)
        assertEquals(10, SwarixPreferences.DEFAULT_APPLE_AUTOMIX_SECONDS)

        val pm = PlayerManager.getInstance(context)
        assertFalse(pm.crossfadeEnabled.value)
        pm.setAppleAutomix(true, 10)
        assertTrue(pm.appleAutomixEnabled.value)
        assertEquals(10, pm.appleAutomixSeconds.value)

        pm.setAppleAutomix(false, 10)
        assertFalse(pm.appleAutomixEnabled.value)
        assertFalse(pm.isAutomixBlending.value)

        // Clamp bounds safeguard
        pm.setAppleAutomix(true, 25)
        assertEquals(15, pm.appleAutomixSeconds.value)
    }
}
