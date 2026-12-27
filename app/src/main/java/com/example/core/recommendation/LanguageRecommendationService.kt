package com.example.core.recommendation

import com.example.core.model.Song

/**
 * Reliable multi-language classification and compatibility scoring service.
 * Supports Hindi, English, Punjabi, Haryanvi, Bhojpuri, Tamil, Telugu,
 * Malayalam, Kannada, Marathi, Bengali, Gujarati, and Instrumental tracks.
 *
 * Uses explicit metadata first, Unicode script detection, genre/album signals,
 * and curated regional artist knowledge without blindly defaulting unknown songs.
 */
object LanguageRecommendationService {

    private val HINDI_ARTISTS = setOf(
        "arijit singh", "pritam", "atif aslam", "shreya ghoshal", "kk", "mohit chauhan",
        "jubin nautiyal", "sachin-jigar", "mithoon", "vishal-shekhar", "jasleen royal",
        "armaan malik", "darshan raval", "asees kaur", "tulsi kumar", "palak muchhal",
        "ankit tiwari", "rahat fateh ali khan", "sonu nigam", "javed ali",
        "shankar-ehsaan-loy", "amit trivedi", "neha kakkar", "shilpa rao",
        "monali thakur", "sunidhi chauhan", "sachet-parampara", "rochak kohli",
        "tanishk bagchi", "vishal mishra", "ami mishra", "mustafa zahid", "jagjit singh",
        "papon", "lucky ali", "kumar sanu", "udit narayan", "alka yagnik", "lata mangeshkar",
        "kishore kumar", "asha bhosle", "mohammed rafi", "vishal dadlani", "shekhar ravjiani",
        "anuv jain", "prateek kuhad", "king", "divine", "mc stan", "seedhe maut", "kr\$na"
    )

    private val PUNJABI_ARTISTS = setOf(
        "sidhu moose wala", "diljit dosanjh", "karan aujla", "ap dhillon", "shubh",
        "gurdas maan", "b praak", "ammy virk", "gurnam bhullar", "jassie gill",
        "harrdy sandhu", "jaani", "maninder buttar", "akhil", "sunanda sharma",
        "prabh gill", "garry sandhu", "mankirt aulakh", "ikky", "byg byrd",
        "the prophec", "sukhe", "mickey singh", "bohemia", "gurinder gill",
        "wazir patar", "cheema y", "bally sagoo", "guru randhawa", "jass manak",
        "imran khan", "amrit maan", "gurlez akhtar", "jordan sandhu", "babbu maan",
        "sharry maan", "satinder sartaaj", "kulwinder billa", "nimrat khaira", "mxrci"
    )

    private val HARYANVI_ARTISTS = setOf(
        "masoom sharma", "dhanda nyoliwala", "bintu pabra", "gulzaar chhaniwala",
        "renuka panwar", "raju punjabi", "ajay hooda", "ruchika jangid",
        "kd desi", "amit saini rohtakiya", "sumit goswami", "sapna choudhary",
        "pranjal dahiya", "khasa aala chahar", "ankit balyan", "vicky gangwa", "dev chouhan"
    )

    private val BHOJPURI_ARTISTS = setOf(
        "pawan singh", "khesari lal yadav", "dinesh lal yadav", "nirahua",
        "ritesh pandey", "akanksha dubey", "pramod premi", "shilpi raj", "neelkamal singh"
    )

    private val TAMIL_ARTISTS = setOf(
        "anirudh ravichander", "a. r. rahman", "a.r. rahman", "yuvan shankar raja",
        "ilaiyaraaja", "sid sriram", "harris jayaraj", "g. v. prakash", "dhanush", "santhosh narayanan"
    )

    private val TELUGU_ARTISTS = setOf(
        "s. thaman", "thaman s", "devi sri prasad", "dsp", "keeravani", "m. m. keeravani",
        "anurag kulkarni", "mangli", "ram miriyala", "armaan malik telugu"
    )

    private val MALAYALAM_ARTISTS = setOf(
        "k. j. yesudas", "yesudas", "shaan rahman", "sushin shyam", "vineeth sreenivasan",
        "gopi sundar", "hesam abdul wahab", "sithara krishnakumar"
    )

    private val KANNADA_ARTISTS = setOf(
        "ravi basrur", "vijay prakash", "sanjith hegde", "chandan shetty", "arjun janya", "raghu dixit"
    )

    private val MARATHI_ARTISTS = setOf(
        "ajay-atul", "ajay atul", "bela shende", "avadhoot gupte", "suresh wadkar", "adarsh shinde"
    )

    private val BENGALI_ARTISTS = setOf(
        "anupam roy", "rupam islam", "fossils", "nachiketa", "iman chakraborty", "srikanta acharya"
    )

    private val GUJARATI_ARTISTS = setOf(
        "kirtidan gadhvi", "kinjal dave", "geeta rabari", "jignesh kaviraj", "aditya gadhvi", "jigardan gadhavi"
    )

    private val ENGLISH_ARTISTS = setOf(
        "the weeknd", "taylor swift", "ed sheeran", "bruno mars", "post malone",
        "dua lipa", "justin bieber", "drake", "billie eilish", "ariana grande",
        "coldplay", "imagine dragons", "charlie puth", "shawn mendes", "maroon 5",
        "adele", "sam smith", "harry styles", "selena gomez", "camila cabello",
        "travis scott", "kendrick lamar", "the chainsmokers", "chainsmokers", "marshmello",
        "david guetta", "linkin park", "queen", "eminem", "rihanna", "beyonce",
        "daft punk", "m83", "sabrina carpenter", "olivia rodrigo", "sza", "alan walker"
    )

    private val INSTRUMENTAL_ARTISTS = setOf(
        "lofi fruits music", "chilledcow", "kavv", "ludovico einaudi",
        "yiruma", "hans zimmer", "max richter", "ambient collective",
        "pt. hariprasad chaurasia", "zakir hussain", "swarix lo-fi studio", "ambient music works"
    )

    private val LANGUAGE_TOKENS = listOf(
        "haryanvi" to "Haryanvi",
        "ragni" to "Haryanvi",
        "bhojpuri" to "Bhojpuri",
        "punjabi" to "Punjabi",
        "bhangra" to "Punjabi",
        "hindi" to "Hindi",
        "bollywood" to "Hindi",
        "filmi" to "Hindi",
        "tamil" to "Tamil",
        "kollywood" to "Tamil",
        "telugu" to "Telugu",
        "tollywood" to "Telugu",
        "malayalam" to "Malayalam",
        "mollywood" to "Malayalam",
        "kannada" to "Kannada",
        "sandalwood" to "Kannada",
        "marathi" to "Marathi",
        "lavani" to "Marathi",
        "bengali" to "Bengali",
        "rabindra" to "Bengali",
        "gujarati" to "Gujarati",
        "garba" to "Gujarati",
        "instrumental" to "Instrumental",
        "lo-fi" to "Instrumental",
        "lofi" to "Instrumental",
        "ambient" to "Instrumental",
        "english" to "English",
        "hollywood" to "English",
        "synthwave" to "English",
        "dance pop" to "English",
        "k-pop" to "English"
    )

    fun normalizeLanguageName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return when (trimmed.lowercase()) {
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
            "unknown" -> "Unknown"
            else -> trimmed.replaceFirstChar { it.uppercase() }
        }
    }

    /**
     * Infers the primary language of a song from reliable metadata first,
     * followed by script detection, genre/album signals, and verified artists.
     * Returns "Unknown" when no reliable signal exists rather than fabricating a guess.
     */
    fun inferLanguage(song: Song): String {
        // 1. Explicit reliable metadata on the Song object
        val normalizedMeta = normalizeLanguageName(song.language)
        if (normalizedMeta.isNotBlank() && normalizedMeta != "Unknown") {
            return normalizedMeta
        }

        // 2. Unicode script detection across title/lyrics
        val scriptText = "${song.title} ${song.lyrics}"
        detectScriptLanguage(scriptText)?.let { return it }

        // 3. Genre / Subgenre / Album explicit language cues
        val metaText = "${song.genre} ${song.subgenre} ${song.album}".lowercase()
        for ((token, lang) in LANGUAGE_TOKENS) {
            if (metaText.contains(token)) {
                return lang
            }
        }

        // 4. Verified Artist-Language Knowledge Registry + Catalog Directory
        val primaryArtistToken = AudioSimilarityService.tokenizeArtists(song.artist).firstOrNull().orEmpty()
        if (primaryArtistToken.isNotBlank()) {
            val catalogArtist = com.example.core.catalog.ArtistCatalogRegistry.findExactOrCloseArtist(primaryArtistToken)
            if (catalogArtist != null && catalogArtist.primaryLanguage.isNotBlank()) {
                return normalizeLanguageName(catalogArtist.primaryLanguage)
            }
        }
        val lowerArtist = song.artist.lowercase()
        if (matchesAnyArtist(lowerArtist, HARYANVI_ARTISTS)) return "Haryanvi"
        if (matchesAnyArtist(lowerArtist, BHOJPURI_ARTISTS)) return "Bhojpuri"
        if (matchesAnyArtist(lowerArtist, PUNJABI_ARTISTS)) return "Punjabi"
        if (matchesAnyArtist(lowerArtist, TAMIL_ARTISTS)) return "Tamil"
        if (matchesAnyArtist(lowerArtist, TELUGU_ARTISTS)) return "Telugu"
        if (matchesAnyArtist(lowerArtist, MALAYALAM_ARTISTS)) return "Malayalam"
        if (matchesAnyArtist(lowerArtist, KANNADA_ARTISTS)) return "Kannada"
        if (matchesAnyArtist(lowerArtist, MARATHI_ARTISTS)) return "Marathi"
        if (matchesAnyArtist(lowerArtist, BENGALI_ARTISTS)) return "Bengali"
        if (matchesAnyArtist(lowerArtist, GUJARATI_ARTISTS)) return "Gujarati"
        if (matchesAnyArtist(lowerArtist, INSTRUMENTAL_ARTISTS)) return "Instrumental"
        if (matchesAnyArtist(lowerArtist, ENGLISH_ARTISTS)) return "English"
        if (matchesAnyArtist(lowerArtist, HINDI_ARTISTS)) return "Hindi"

        // 5. Fallback heuristic on explicit English rock/pop genres
        val lowerGenre = song.genre.lowercase()
        if (lowerGenre in setOf("rock", "pop", "synthwave", "edm", "r&b", "metal", "indie rock", "dance pop", "electronic")) {
            return "English"
        }

        return "Unknown"
    }

    private fun matchesAnyArtist(lowerArtist: String, artists: Set<String>): Boolean {
        if (lowerArtist.isBlank()) return false
        return artists.any { known ->
            lowerArtist == known ||
                lowerArtist.contains(known) ||
                (lowerArtist.length >= 4 && known.contains(lowerArtist))
        }
    }

    private fun detectScriptLanguage(text: String): String? {
        for (ch in text) {
            when (ch.code) {
                in 0x0A00..0x0A7F -> return "Punjabi" // Gurmukhi
                in 0x0B80..0x0BFF -> return "Tamil"
                in 0x0C00..0x0C7F -> return "Telugu"
                in 0x0D00..0x0D7F -> return "Malayalam"
                in 0x0C80..0x0CFF -> return "Kannada"
                in 0x0980..0x09FF -> return "Bengali"
                in 0x0A80..0x0AFF -> return "Gujarati"
                in 0x0900..0x097F -> return "Hindi" // Devanagari (Hindi/Marathi/Haryanvi/Bhojpuri)
            }
        }
        return null
    }

    /**
     * Evaluates normalized [0.0 .. 1.0] language compatibility between candidate and seed/context.
     * Strong negative penalty flag if languages hard-clash without user cross-lingual preference.
     */
    fun computeLanguageCompatibility(
        candidateLang: String,
        baseLang: String,
        userProfile: UserTasteProfile?,
        explicitPreferredLanguages: Set<String> = emptySet(),
        personalizationEnabled: Boolean = true
    ): Pair<Double, Boolean> {
        val normBase = normalizeLanguageName(baseLang).ifBlank { "Unknown" }
        val normCand = normalizeLanguageName(candidateLang).ifBlank { "Unknown" }

        if (normBase == "Unknown" || normCand == "Unknown") {
            // Do not fabricate certainty when language metadata is missing
            return 0.45 to false
        }

        if (normBase.equals(normCand, ignoreCase = true)) {
            return 1.0 to false
        }

        if (normBase == "Instrumental" || normCand == "Instrumental") {
            return 0.65 to false
        }

        val userLangWeight = if (personalizationEnabled) {
            val profileSupport = userProfile?.languageAffinities?.get(normCand) ?: 0.0
            val explicitSupport = if (explicitPreferredLanguages.any { it.equals(normCand, ignoreCase = true) }) 1.0 else 0.0
            val preferredSetSupport = if (userProfile?.preferredLanguages?.any { it.equals(normCand, ignoreCase = true) } == true) 0.5 else 0.0
            maxOf(profileSupport, explicitSupport, preferredSetSupport)
        } else {
            0.0
        }

        // Closely related North Indian acoustic overlap only if user explicitly listens to both
        val isNorthIndianBridge = (normBase in setOf("Hindi", "Punjabi", "Haryanvi") &&
            normCand in setOf("Hindi", "Punjabi", "Haryanvi"))

        return when {
            userLangWeight >= 0.45 && isNorthIndianBridge -> 0.55 to false
            userLangWeight >= 0.70 -> 0.40 to false // User clearly loves both languages (controlled discovery)
            else -> 0.0 to true // Language clash! Block/strongly penalize
        }
    }
}
