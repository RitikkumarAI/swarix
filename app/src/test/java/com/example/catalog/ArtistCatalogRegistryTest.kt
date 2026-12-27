package com.example.catalog

import com.example.core.catalog.ArtistCatalogRegistry
import com.example.core.catalog.ArtistRegionCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistCatalogRegistryTest {

    @Test
    fun allSixCategoriesContainPopularSingers() {
        for (category in ArtistRegionCategory.entries) {
            val artists = ArtistCatalogRegistry.toDomainArtists(category)
            assertTrue("Category ${category.name} should not be empty", artists.isNotEmpty())
        }
        assertTrue(ArtistCatalogRegistry.allArtists.size >= 150)
    }

    @Test
    fun bollywoodPunjabiHaryanviSouthIndieRapSingersResolveCleanly() {
        val sampleRequiredSingers = listOf(
            // Bollywood Male & Female
            "Arijit Singh", "Sonu Nigam", "Udit Narayan", "Kumar Sanu", "KK", "Atif Aslam",
            "Jubin Nautiyal", "Rahat Fateh Ali Khan", "Shreya Ghoshal", "Sunidhi Chauhan",
            "Alka Yagnik", "Neha Kakkar", "Asees Kaur", "Madhubanti Bagchi",
            // Punjabi
            "Diljit Dosanjh", "Karan Aujla", "AP Dhillon", "Sidhu Moose Wala", "Shubh",
            "Sunanda Sharma", "Nimrat Khaira", "Gurlez Akhtar", "Prabh Gill",
            // Haryanvi
            "Masoom Sharma", "KD", "Gulzaar Chhaniwala", "Ajay Hooda", "Dhanda Nyoliwala",
            "Renuka Panwar", "Ruchika Jangid", "Anjali 99", "Manisha Sharma",
            // Indie Pop
            "Anuv Jain", "Prateek Kuhad", "When Chai Met Toast", "The Local Train",
            "Ritviz", "Mitraz", "Aditya Rikhari", "Jasleen Royal", "Hanumankind",
            // South Indian (Tamil, Telugu, Malayalam, Kannada)
            "Anirudh Ravichander", "Sid Sriram", "A.R. Rahman", "K. S. Chithra",
            "K. S. Harisankar", "Sushin Shyam", "Vijay Prakash", "Sanjith Hegde",
            // Indian Rap / Hip-Hop
            "Divine", "Emiway Bantai", "MC Stan", "KR\$NA", "Seedhe Maut", "GD 47"
        )

        for (singer in sampleRequiredSingers) {
            val found = ArtistCatalogRegistry.findExactOrCloseArtist(singer)
            assertNotNull("Expected registered singer: $singer", found)
        }
    }

    @Test
    fun aliasesAndCompoundQueriesResolveAtifAslamAndArijit() {
        val atif1 = ArtistCatalogRegistry.findExactOrCloseArtist("atif aslam")
        val atif2 = ArtistCatalogRegistry.findExactOrCloseArtist("Atif Aslam songs")
        val atif3 = ArtistCatalogRegistry.findExactOrCloseArtist("Best of Atif Aslam")
        val kk = ArtistCatalogRegistry.findExactOrCloseArtist("kk")
        val krsna = ArtistCatalogRegistry.findExactOrCloseArtist("krsna")

        assertEquals("Atif Aslam", atif1?.name)
        assertEquals("Atif Aslam", atif2?.name)
        assertEquals("Atif Aslam", atif3?.name)
        assertEquals("KK", kk?.name)
        assertEquals("KR\$NA", krsna?.name)
    }

    @Test
    fun globalPopAndInternationalChartArtistsResolveCleanly() {
        val globalStars = listOf(
            "Taylor Swift", "The Weeknd", "Sabrina Carpenter",
            "Billie Eilish", "Ed Sheeran", "Bruno Mars", "BTS", "Drake"
        )
        for (artist in globalStars) {
            val found = ArtistCatalogRegistry.findExactOrCloseArtist(artist)
            assertNotNull("Expected global chart artist: $artist", found)
            assertEquals(ArtistRegionCategory.GLOBAL, found?.category)
        }
        assertEquals("Taylor Swift", ArtistCatalogRegistry.findExactOrCloseArtist("taylor")?.name)
        assertEquals("The Weeknd", ArtistCatalogRegistry.findExactOrCloseArtist("weeknd")?.name)
    }
}
