package com.example.core.catalog

import com.example.core.model.Artist

enum class ArtistRegionCategory(val displayName: String) {
    BOLLYWOOD("Bollywood / Hindi"),
    PUNJABI("Punjabi"),
    HARYANVI("Haryanvi"),
    INDIE("Indian Indie Pop"),
    SOUTH_INDIAN("South Indian"),
    HIP_HOP("Indian Rap / Hip-Hop"),
    GLOBAL("Global / Hollywood & Pop")
}

data class RegisteredArtist(
    val name: String,
    val category: ArtistRegionCategory,
    val subCategory: String,
    val artworkUri: String = "",
    val aliases: List<String> = emptyList(),
    val primaryLanguage: String = "Hindi"
)

/**
 * Complete directory of popular Indian Bollywood, Punjabi, Haryanvi,
 * Indie Pop, South Indian (Tamil/Telugu/Malayalam/Kannada), and Hip-Hop artists.
 */
object ArtistCatalogRegistry {

    private fun art(name: String): String = ""

    private fun entry(
        name: String,
        cat: ArtistRegionCategory,
        sub: String,
        lang: String,
        aliases: List<String> = emptyList()
    ) = RegisteredArtist(name, cat, sub, art(name), aliases, lang)

    val allArtists: List<RegisteredArtist> = listOf(
        // 1. Bollywood / Hindi Playback - Male
        entry("Arijit Singh", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("arijit")),
        entry("Sonu Nigam", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("sonu")),
        entry("Udit Narayan", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("udit")),
        entry("Kumar Sanu", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("sanu")),
        entry("KK", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("krishnakumar kunnath", "kay kay")),
        entry("Shaan", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("shantanu mukherjee")),
        entry("Mohit Chauhan", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Atif Aslam", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("atif")),
        entry("Jubin Nautiyal", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("jubin")),
        entry("Armaan Malik", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("armaan")),
        entry("Ankit Tiwari", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Vishal Mishra", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Benny Dayal", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Javed Ali", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Rahat Fateh Ali Khan", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("rahat", "rfak")),
        entry("Kailash Kher", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Mika Singh", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("mika")),
        entry("Himesh Reshammiya", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("himesh")),
        entry("Sukhwinder Singh", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Shankar Mahadevan", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Vishal Dadlani", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("K.K. Menon", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("kk menon")),
        entry("Adnan Sami", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Amit Trivedi", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Sachet Tandon", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("sachet")),
        entry("B Praak", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("bpraak")),
        entry("Papon", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("angaraag mahanta")),
        entry("Darshan Raval", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("darshan")),
        entry("Gajendra Verma", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Anuv Jain", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Aditya Narayan", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        // 1. Bollywood / Hindi Playback - Female
        entry("Shreya Ghoshal", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi", listOf("shreya")),
        entry("Sunidhi Chauhan", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi", listOf("sunidhi")),
        entry("Alka Yagnik", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi", listOf("alka")),
        entry("Neha Kakkar", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi", listOf("neha")),
        entry("Tulsi Kumar", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Palak Muchhal", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Monali Thakur", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Shilpa Rao", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Neeti Mohan", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Shalmali Kholgade", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Jonita Gandhi", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Kanika Kapoor", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Asees Kaur", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi", listOf("asees")),
        entry("Dhvani Bhanushali", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Jasmine Sandlas", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Rekha Bhardwaj", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Kavita Krishnamurthy", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Sadhana Sargam", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Chinmayi", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi", listOf("chinmayi sripada")),
        entry("Harshdeep Kaur", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Antara Mitra", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Shreya Jain", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Anuradha Paudwal", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Madhubanti Bagchi", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Shilpa Shinde", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi"),
        entry("Kishore Kumar", ArtistRegionCategory.BOLLYWOOD, "Classic Legend", "Hindi", listOf("kishore da", "kishor kumar")),
        entry("Mohammed Rafi", ArtistRegionCategory.BOLLYWOOD, "Classic Legend", "Hindi", listOf("rafi", "mohd rafi", "mohammad rafi")),
        entry("Lata Mangeshkar", ArtistRegionCategory.BOLLYWOOD, "Classic Legend", "Hindi", listOf("lata ji", "lata didi")),
        entry("Asha Bhosle", ArtistRegionCategory.BOLLYWOOD, "Classic Legend", "Hindi", listOf("asha ji")),
        entry("Mukesh", ArtistRegionCategory.BOLLYWOOD, "Classic Legend", "Hindi", listOf("mukesh chand")),
        entry("Jagjit Singh", ArtistRegionCategory.BOLLYWOOD, "Ghazal Maestro", "Hindi", listOf("jagjit")),
        entry("Nusrat Fateh Ali Khan", ArtistRegionCategory.BOLLYWOOD, "Qawwali & Sufi", "Hindi", listOf("nfak", "nusrat")),
        entry("Pritam", ArtistRegionCategory.BOLLYWOOD, "Composer & Hits", "Hindi", listOf("pritam chakraborty")),
        entry("Vishal-Shekhar", ArtistRegionCategory.BOLLYWOOD, "Composer Duo", "Hindi", listOf("vishal shekhar")),
        entry("Mithoon", ArtistRegionCategory.BOLLYWOOD, "Composer & Ballads", "Hindi"),
        entry("Sachin-Jigar", ArtistRegionCategory.BOLLYWOOD, "Composer Duo", "Hindi", listOf("sachin jigar")),
        entry("Stebin Ben", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("stebin")),
        entry("Rohanpreet Singh", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("rohanpreet")),
        entry("Yasser Desai", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi", listOf("yasser")),
        entry("Shafqat Amanat Ali", ArtistRegionCategory.BOLLYWOOD, "Sufi & Playback", "Hindi", listOf("shafqat")),
        entry("Roop Kumar Rathod", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Kunal Ganjawala", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Ash King", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Abhijeet Bhattacharya", ArtistRegionCategory.BOLLYWOOD, "90s Playback", "Hindi", listOf("abhijeet")),
        entry("Vinod Rathod", ArtistRegionCategory.BOLLYWOOD, "90s Playback", "Hindi"),
        entry("Hariharan", ArtistRegionCategory.BOLLYWOOD, "Playback & Ghazal", "Hindi"),
        entry("S.P. Balasubrahmanyam", ArtistRegionCategory.BOLLYWOOD, "Classic Legend", "Hindi", listOf("spb", "s p balasubrahmanyam")),
        entry("K. J. Yesudas", ArtistRegionCategory.BOLLYWOOD, "Classic Legend", "Hindi", listOf("yesudas")),
        entry("Lucky Ali", ArtistRegionCategory.BOLLYWOOD, "Indie & Bollywood", "Hindi"),
        entry("Kavita Seth", ArtistRegionCategory.BOLLYWOOD, "Sufi & Playback", "Hindi"),
        entry("Sachet-Parampara", ArtistRegionCategory.BOLLYWOOD, "Composer & Playback", "Hindi", listOf("parampara tandon", "sachet parampara")),
        entry("Raghav Chaitanya", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Shankar-Ehsaan-Loy", ArtistRegionCategory.BOLLYWOOD, "Composer Trio", "Hindi", listOf("shankar ehsaan loy")),
        entry("Salim-Sulaiman", ArtistRegionCategory.BOLLYWOOD, "Composer Duo", "Hindi", listOf("salim sulaiman")),
        entry("A.R. Rahman", ArtistRegionCategory.BOLLYWOOD, "Bollywood Maestro", "Hindi", listOf("ar rahman", "rahman")),
        entry("Jasleen Royal", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi", listOf("jasleen")),
        entry("Ami Mishra", ArtistRegionCategory.BOLLYWOOD, "Male Playback", "Hindi"),
        entry("Mustafa Zahid", ArtistRegionCategory.BOLLYWOOD, "Rock & Bollywood", "Hindi"),
        entry("Pranay M. Rijia", ArtistRegionCategory.BOLLYWOOD, "Composer & Horror Hits", "Hindi", listOf("pranay rijia", "pranaay", "m rijia", "m. rijia", "pranay mahesh rijia")),
        entry("Jeet Gannguli", ArtistRegionCategory.BOLLYWOOD, "Romantic & Horror Composer", "Hindi", listOf("jeet ganguly", "jeet ganguli")),
        entry("Chirantann Bhatt", ArtistRegionCategory.BOLLYWOOD, "Horror & Romantic Composer", "Hindi", listOf("chirantan bhatt")),
        entry("Harshit Saxena", ArtistRegionCategory.BOLLYWOOD, "Composer & Singer", "Hindi"),
        entry("Sangeet-Siddharth", ArtistRegionCategory.BOLLYWOOD, "Composer Duo", "Hindi", listOf("sangeet siddharth", "sangeet haldipur", "siddharth haldipur")),
        entry("Raju Singh", ArtistRegionCategory.BOLLYWOOD, "Horror & Score Composer", "Hindi"),
        entry("Sohail Sen", ArtistRegionCategory.BOLLYWOOD, "Composer & Hits", "Hindi"),
        entry("Jatin-Lalit", ArtistRegionCategory.BOLLYWOOD, "90s Romantic Composers", "Hindi", listOf("jatin lalit")),
        entry("Nadeem-Shravan", ArtistRegionCategory.BOLLYWOOD, "90s Romantic & Horror", "Hindi", listOf("nadeem shravan")),
        entry("Amaal Mallik", ArtistRegionCategory.BOLLYWOOD, "Romantic Composer", "Hindi", listOf("amaal malik")),
        entry("Nikhita Gandhi", ArtistRegionCategory.BOLLYWOOD, "Female Playback", "Hindi", listOf("nikita gandhi")),
        entry("Falak Shabir", ArtistRegionCategory.BOLLYWOOD, "Romantic Playback", "Hindi"),
        entry("Rochak Kohli", ArtistRegionCategory.BOLLYWOOD, "Composer & Singer", "Hindi"),
        entry("Tanishk Bagchi", ArtistRegionCategory.BOLLYWOOD, "Composer & Hits", "Hindi"),
        entry("Daler Mehndi", ArtistRegionCategory.BOLLYWOOD, "Bhangra & Bollywood", "Hindi"),
        entry("Prateek Kuhad", ArtistRegionCategory.BOLLYWOOD, "Indie Acoustic", "Hindi"),
        entry("Zaeden", ArtistRegionCategory.BOLLYWOOD, "Indie Pop", "Hindi"),

        // 2. Punjabi Singers - Male
        entry("Diljit Dosanjh", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("diljit")),
        entry("Karan Aujla", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("aujla")),
        entry("AP Dhillon", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("ap dhillon", "amritpal dhillon")),
        entry("Shubh", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Sidhu Moose Wala", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("sidhu", "moosewala", "moose wala")),
        entry("Guru Randhawa", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("guru")),
        entry("Yo Yo Honey Singh", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("honey singh", "yo yo")),
        entry("Badshah", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Harrdy Sandhu", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("hardy sandhu")),
        entry("Jass Manak", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Parmish Verma", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Ammy Virk", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Gippy Grewal", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Ninja", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Ranjit Bawa", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Amrit Maan", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Jassie Gill", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("jassi gill")),
        entry("Mankirt Aulakh", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Sharry Mann", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Sajjan Adeeb", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Jordan Sandhu", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Garry Sandhu", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Pav Dharia", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Mickey Singh", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("R Nait", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Kaka", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Singga", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Khan Bhaini", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Talwiinder", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("talwinder")),
        entry("Cheema Y", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Gurinder Gill", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Ikka", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Raftaar", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Bohemia", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Sukha", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Prem Dhillon", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Navaan Sandhu", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Sartaj Virk", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Satinder Sartaaj", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("sartaaj")),
        entry("Gurnam Bhullar", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("The PropheC", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("prophec")),
        entry("Shinda Kahlon", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Arjan Dhillon", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("arjan")),
        entry("Babbu Maan", ArtistRegionCategory.PUNJABI, "Punjabi Legend", "Punjabi"),
        entry("Amar Singh Chamkila", ArtistRegionCategory.PUNJABI, "Punjabi Legend", "Punjabi", listOf("chamkila")),
        entry("Hustinder", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Tegi Pannu", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Nirmaan", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        entry("Sukh-E", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi", listOf("sukhe", "sukh e", "muzical doctorz")),
        entry("Gurdas Maan", ArtistRegionCategory.PUNJABI, "Punjabi Legend", "Punjabi"),
        entry("Harbhajan Mann", ArtistRegionCategory.PUNJABI, "Punjabi Legend", "Punjabi"),
        entry("Kulwinder Billa", ArtistRegionCategory.PUNJABI, "Male Punjabi", "Punjabi"),
        // 2. Punjabi Singers - Female
        entry("Sunanda Sharma", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Nimrat Khaira", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Jenny Johal", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Miss Pooja", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Kaur B", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Gurlez Akhtar", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Afsana Khan", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Shipra Goyal", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Simar Kaur", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Neha Bhasin", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Ritu Bhaggi", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Sukhdeep Grewal", ArtistRegionCategory.PUNJABI, "Female Punjabi", "Punjabi"),
        entry("Prabh Gill", ArtistRegionCategory.PUNJABI, "Female/Collab Punjabi", "Punjabi"),

        // 3. Haryanvi Singers - Male
        entry("Masoom Sharma", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("masoom")),
        entry("KD", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("kuldeep kaushik", "kd haryanvi")),
        entry("Amit Saini Rohtakiya", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("amit saini")),
        entry("Khasa Aala Chahar", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("khasa aala")),
        entry("Gulzaar Chhaniwala", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("gulzaar")),
        entry("Raju Punjabi", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Ajay Hooda", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Diler Kharkiya", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Amanraj Gill", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Bintu Pabra", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("UK Haryanvi", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Surender Romio", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Raj Mawar", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Vikas Kumar", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Devender Ahlawat", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("DG Immortals", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Dhanda Nyoliwala", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("dhanda")),
        entry("KD Desi Rock", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Amit Dhull", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("TR Panchal", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Mohit Sharma", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Banjaare", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Sumit Goswami", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("sumit goswami haryanvi")),
        entry("Ndee Kundu", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("ndee")),
        entry("Vishvajeet Choudhary", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("vishvajeet")),
        entry("Ramkesh Jiwanpurwala", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi", listOf("ramkesh")),
        entry("Virender Dahiya", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Aman Jaji", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Harsh Likhari", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("KP Kundu", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        entry("Kay D", ArtistRegionCategory.HARYANVI, "Male Haryanvi", "Haryanvi"),
        // 3. Haryanvi Singers - Female
        entry("Renuka Panwar", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi", listOf("renuka")),
        entry("Pranjal Dahiya", ArtistRegionCategory.HARYANVI, "Haryanvi Star", "Haryanvi", listOf("pranjal")),
        entry("Sapna Choudhary", ArtistRegionCategory.HARYANVI, "Haryanvi Queen", "Haryanvi", listOf("sapna choudhary", "sapna")),
        entry("Ruchika Jangid", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi", listOf("ruchika")),
        entry("Anjali 99", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("Komal Chaudhary", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("Nonu Rana", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("Swara Verma", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("Sheenam Katholic", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("AK Jatti", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("Mahi Panchal", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("Priya", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi", listOf("priya haryanvi")),
        entry("Kanchan Nagar", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("Sushila Takhar", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),
        entry("Manisha Sharma", ArtistRegionCategory.HARYANVI, "Female Haryanvi", "Haryanvi"),

        // 4. Indian Independent / Indie Pop
        entry("Prateek Kuhad", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi", listOf("kuhad")),
        entry("King", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi", listOf("king rocco")),
        entry("Zaeden", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("When Chai Met Toast", ArtistRegionCategory.INDIE, "Indie Pop", "English"),
        entry("The Local Train", ArtistRegionCategory.INDIE, "Indie Rock", "Hindi"),
        entry("Ritviz", ArtistRegionCategory.INDIE, "Indie Electronic", "Hindi"),
        entry("Mitraz", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Aditya Rikhari", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Taba Chake", ArtistRegionCategory.INDIE, "Indie Folk", "Hindi"),
        entry("Arjun Kanungo", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Sachet-Parampara", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi", listOf("sachet parampara")),
        entry("Faheem Abdullah", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Kushagra", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Raghav Chaitanya", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("OAFF", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Savera", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Nikhita Gandhi", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Lisa Mishra", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Shirley Setia", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Amaal Mallik", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Jasleen Royal", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi", listOf("jasleen")),
        entry("Sanam", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi", listOf("sanam puri")),
        entry("Yashraj", ArtistRegionCategory.INDIE, "Indie Pop", "Hindi"),
        entry("Hanumankind", ArtistRegionCategory.INDIE, "Indie Rap", "English"),

        // 5. South Indian - Tamil
        entry("Anirudh Ravichander", ArtistRegionCategory.SOUTH_INDIAN, "Tamil", "Tamil", listOf("anirudh")),
        entry("Sid Sriram", ArtistRegionCategory.SOUTH_INDIAN, "Tamil & Telugu", "Tamil"),
        entry("Dhee", ArtistRegionCategory.SOUTH_INDIAN, "Tamil", "Tamil"),
        entry("A.R. Rahman", ArtistRegionCategory.SOUTH_INDIAN, "Tamil & Hindi", "Tamil", listOf("ar rahman", "rahman")),
        entry("Shweta Mohan", ArtistRegionCategory.SOUTH_INDIAN, "Tamil", "Tamil"),
        entry("Haricharan", ArtistRegionCategory.SOUTH_INDIAN, "Tamil", "Tamil"),
        entry("Vijay Yesudas", ArtistRegionCategory.SOUTH_INDIAN, "Tamil & Malayalam", "Tamil"),
        entry("Saindhavi", ArtistRegionCategory.SOUTH_INDIAN, "Tamil", "Tamil"),
        entry("Sean Roldan", ArtistRegionCategory.SOUTH_INDIAN, "Tamil", "Tamil"),
        entry("S.P. Charan", ArtistRegionCategory.SOUTH_INDIAN, "Tamil & Telugu", "Tamil", listOf("sp charan", "s p charan")),
        entry("Andrea Jeremiah", ArtistRegionCategory.SOUTH_INDIAN, "Tamil", "Tamil"),
        entry("Sai Abhyankkar", ArtistRegionCategory.SOUTH_INDIAN, "Tamil", "Tamil"),
        // 5. South Indian - Telugu
        entry("Anurag Kulkarni", ArtistRegionCategory.SOUTH_INDIAN, "Telugu", "Telugu"),
        entry("Ram Miriyala", ArtistRegionCategory.SOUTH_INDIAN, "Telugu", "Telugu"),
        entry("Mangli", ArtistRegionCategory.SOUTH_INDIAN, "Telugu", "Telugu"),
        entry("Rahul Sipligunj", ArtistRegionCategory.SOUTH_INDIAN, "Telugu", "Telugu"),
        entry("Karthik", ArtistRegionCategory.SOUTH_INDIAN, "Telugu", "Telugu", listOf("karthik singer")),
        entry("Geetha Madhuri", ArtistRegionCategory.SOUTH_INDIAN, "Telugu", "Telugu"),
        entry("Revanth", ArtistRegionCategory.SOUTH_INDIAN, "Telugu", "Telugu"),
        // 5. South Indian - Malayalam
        entry("K. S. Harisankar", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam", listOf("ks harisankar", "harisankar")),
        entry("Vineeth Sreenivasan", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam"),
        entry("Sithara Krishnakumar", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam", listOf("sithara")),
        entry("K. S. Chithra", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam", listOf("ks chithra", "chithra")),
        entry("Job Kurian", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam"),
        entry("Sooraj Santhosh", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam"),
        entry("Sushin Shyam", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam"),
        entry("Pradeep Kumar", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam"),
        entry("Dabzee", ArtistRegionCategory.SOUTH_INDIAN, "Malayalam", "Malayalam"),
        // 5. South Indian - Kannada
        entry("Vijay Prakash", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada"),
        entry("Arjun Janya", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada"),
        entry("Raghu Dixit", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada"),
        entry("Sanjith Hegde", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada"),
        entry("Chandan Shetty", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada"),
        entry("Vasishta N. Simha", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada", listOf("vasishta simha")),
        entry("Shashank Sheshagiri", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada"),
        entry("Ananya Bhat", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada"),
        entry("Vasuki Vaibhav", ArtistRegionCategory.SOUTH_INDIAN, "Kannada", "Kannada"),

        // 6. Indian Rap / Hip-Hop
        entry("Divine", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi", listOf("vivian fernandes")),
        entry("Emiway Bantai", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi", listOf("emiway")),
        entry("MC Stan", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi"),
        entry("KR\$NA", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi", listOf("krsna", "krishna")),
        entry("Seedhe Maut", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi"),
        entry("Fotty Seven", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi"),
        entry("Dino James", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi"),
        entry("Brodha V", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "English"),
        entry("Muhfaad", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi"),
        entry("Karma", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi", listOf("karma rapper")),
        entry("Sikander Kahlon", ArtistRegionCategory.HIP_HOP, "Punjabi Hip-Hop", "Punjabi"),
        entry("Paradox", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi"),
        entry("Rebel 7", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi"),
        entry("MC Square", ArtistRegionCategory.HIP_HOP, "Haryanvi Hip-Hop", "Haryanvi"),
        entry("GD 47", ArtistRegionCategory.HIP_HOP, "Indian Hip-Hop", "Hindi"),

        // 7. Global / Hollywood / Spotify & Apple Music Pop Icons
        entry("Taylor Swift", ArtistRegionCategory.GLOBAL, "Global Pop", "English", listOf("taylor")),
        entry("The Weeknd", ArtistRegionCategory.GLOBAL, "R&B / Pop", "English", listOf("weeknd", "abel tesfaye")),
        entry("Ed Sheeran", ArtistRegionCategory.GLOBAL, "Acoustic Pop", "English", listOf("sheeran")),
        entry("Sabrina Carpenter", ArtistRegionCategory.GLOBAL, "Global Pop", "English", listOf("sabrina")),
        entry("Billie Eilish", ArtistRegionCategory.GLOBAL, "Alt Pop", "English", listOf("billie")),
        entry("Bruno Mars", ArtistRegionCategory.GLOBAL, "Pop / Funk", "English", listOf("bruno")),
        entry("Lady Gaga", ArtistRegionCategory.GLOBAL, "Global Pop", "English", listOf("gaga")),
        entry("Drake", ArtistRegionCategory.GLOBAL, "Global Hip-Hop", "English", listOf("drizzy")),
        entry("Ariana Grande", ArtistRegionCategory.GLOBAL, "Global Pop", "English", listOf("ariana")),
        entry("Dua Lipa", ArtistRegionCategory.GLOBAL, "Dance Pop", "English", listOf("dua")),
        entry("Justin Bieber", ArtistRegionCategory.GLOBAL, "Global Pop", "English", listOf("bieber", "jb")),
        entry("Eminem", ArtistRegionCategory.GLOBAL, "Hip-Hop", "English", listOf("slim shady", "marshall mathers")),
        entry("Coldplay", ArtistRegionCategory.GLOBAL, "Alt Rock", "English"),
        entry("Imagine Dragons", ArtistRegionCategory.GLOBAL, "Pop Rock", "English"),
        entry("Post Malone", ArtistRegionCategory.GLOBAL, "Pop Rap", "English"),
        entry("Kendrick Lamar", ArtistRegionCategory.GLOBAL, "Hip-Hop", "English", listOf("kendrick", "kdot")),
        entry("SZA", ArtistRegionCategory.GLOBAL, "R&B", "English"),
        entry("Olivia Rodrigo", ArtistRegionCategory.GLOBAL, "Pop Rock", "English"),
        entry("BTS", ArtistRegionCategory.GLOBAL, "K-Pop", "Korean", listOf("bangtan")),
        entry("BLACKPINK", ArtistRegionCategory.GLOBAL, "K-Pop", "Korean", listOf("black pink")),
        entry("Alan Walker", ArtistRegionCategory.GLOBAL, "Electronic / EDM", "English", listOf("walker")),
        entry("Linkin Park", ArtistRegionCategory.GLOBAL, "Rock", "English"),
        entry("Maroon 5", ArtistRegionCategory.GLOBAL, "Pop Rock", "English"),
        entry("Shawn Mendes", ArtistRegionCategory.GLOBAL, "Pop", "English"),
        entry("Adele", ArtistRegionCategory.GLOBAL, "Soul / Pop", "English"),
        entry("Travis Scott", ArtistRegionCategory.GLOBAL, "Hip-Hop", "English"),
        entry("Bad Bunny", ArtistRegionCategory.GLOBAL, "Latin Pop", "Spanish"),
        entry("Harry Styles", ArtistRegionCategory.GLOBAL, "Pop Rock", "English"),
        entry("Charlie Puth", ArtistRegionCategory.GLOBAL, "Pop", "English"),
        entry("Selena Gomez", ArtistRegionCategory.GLOBAL, "Pop", "English"),
        entry("ZAYN", ArtistRegionCategory.GLOBAL, "R&B / Pop", "English", listOf("zayn malik")),
        entry("Rihanna", ArtistRegionCategory.GLOBAL, "Pop / R&B", "English")
    ).distinctBy { it.name.lowercase() }

    fun toDomainArtists(category: ArtistRegionCategory? = null): List<Artist> {
        val list = if (category == null) allArtists else allArtists.filter { it.category == category }
        return list.map {
            val cachedPortrait = try {
                com.example.data.remote.JioSaavnService.getCachedArtistPortrait(it.name)
            } catch (_: Throwable) {
                ""
            }
            Artist(
                name = it.name,
                songCount = 50,
                artworkUri = cachedPortrait.ifBlank { it.artworkUri }
            )
        }
    }

    /**
     * Resolves an exact or close singer match when the user types an artist's name or alias.
     */
    fun findExactOrCloseArtist(query: String): RegisteredArtist? {
        val q = query.trim().lowercase()
        if (q.length < 2) return null

        // Clean trailing/leading common search words like "songs", "best of", "hits"
        val cleaned = q
            .replace(" songs", "")
            .replace(" top hits", "")
            .replace(" hits", "")
            .replace(" playlist", "")
            .replace(" albums", "")
            .replace("best of ", "")
            .replace("this is ", "")
            .trim()
        if (cleaned.length < 2) return null

        return allArtists.firstOrNull { a ->
            a.name.equals(cleaned, ignoreCase = true) ||
                a.aliases.any { it.equals(cleaned, ignoreCase = true) }
        } ?: allArtists.firstOrNull { a ->
            a.name.lowercase().startsWith(cleaned) && cleaned.length >= 4
        } ?: if (cleaned.length >= 4) findFuzzyArtist(cleaned) else null
    }

    /**
     * Resolves a singer despite spelling mistakes (e.g. "masom shrma", "arjit sing", "gulzar chaniwala").
     */
    fun findFuzzyArtist(query: String): RegisteredArtist? {
        val cleaned = com.example.core.search.SwarixElasticVectorSearchEngine.normalize(query)
        if (cleaned.length < 4) return null
        val qPhonetic = com.example.core.search.SwarixElasticVectorSearchEngine.normalizePhonetic(cleaned)

        var bestArtist: RegisteredArtist? = null
        var bestScore = Int.MAX_VALUE

        for (artist in allArtists) {
            val candidates = listOf(artist.name.lowercase()) + artist.aliases.map { it.lowercase() }
            for (cand in candidates) {
                if (cand.length < 4) continue
                if (cand == cleaned) return artist
                val candPhonetic = com.example.core.search.SwarixElasticVectorSearchEngine.normalizePhonetic(cand)
                if (qPhonetic.length >= 4 && qPhonetic == candPhonetic) return artist

                if (kotlin.math.abs(cand.length - cleaned.length) <= 3) {
                    val dist = com.example.core.search.SwarixElasticVectorSearchEngine.damerauLevenshtein(cleaned, cand)
                    val maxAllowed = when {
                        cand.length >= 12 -> 3
                        cand.length >= 6 -> 2
                        else -> 1
                    }
                    if (dist <= maxAllowed && dist < bestScore) {
                        bestScore = dist
                        bestArtist = artist
                    }
                }
            }
        }
        return bestArtist
    }

    /**
     * Finds all matching registered singers for Search's Artist Spotlight & Directory.
     */
    fun findMatchingArtists(query: String): List<RegisteredArtist> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return emptyList()
        val exact = findExactOrCloseArtist(q)
        val fuzzy = if (exact == null && q.length >= 4) findFuzzyArtist(q) else null
        val matches = allArtists.filter { a ->
            a.name.lowercase().contains(q) ||
                q.contains(a.name.lowercase()) ||
                a.aliases.any { it.lowercase().contains(q) || q.contains(it.lowercase()) }
        }
        val combined = listOfNotNull(exact, fuzzy) + matches
        return combined.distinctBy { it.name.lowercase() }
    }
}
