package com.music.bitchord.ui.onboarding

/**
 * The artists onboarding offers, per music language: well-known names, looked
 * up on YouTube Music when the page opens (a name that does not resolve can't
 * be picked). A language with no list here falls back to English.
 */
internal object OnboardingStarters {
    private val byLanguage: Map<String, List<String>> = mapOf(
        "malayalam" to listOf(
            "Sushin Shyam", "Vidyasagar", "Gopi Sundar", "Hesham Abdul Wahab", "Shaan Rahman", "Jakes Bejoy",
            "K. S. Chithra", "Vineeth Sreenivasan", "Sithara Krishnakumar", "Vijay Yesudas", "Job Kurian",
            "Bijibal", "M. Jayachandran", "Rex Vijayan", "Dabzee", "Thaikkudam Bridge", "Karthik", "Haricharan",
            "Madhu Balakrishnan", "Najim Arshad", "Neha Nair", "Yakzan Gary Pereira",
        ),
        "english" to listOf(
            "Taylor Swift", "The Weeknd", "Ed Sheeran", "Dua Lipa", "Billie Eilish", "Drake", "Post Malone",
            "Ariana Grande", "Coldplay", "Imagine Dragons", "Bruno Mars", "Eminem", "Adele", "Harry Styles",
            "Olivia Rodrigo", "Justin Bieber", "Sabrina Carpenter", "Kendrick Lamar", "Linkin Park", "Maroon 5",
            "Charlie Puth", "Shawn Mendes", "Travis Scott", "SZA",
        ),
        "hindi" to listOf(
            "Arijit Singh", "Shreya Ghoshal", "A. R. Rahman", "Pritam", "Atif Aslam", "Sonu Nigam", "Neha Kakkar",
            "Badshah", "Jubin Nautiyal", "Sunidhi Chauhan", "Kishore Kumar", "Lata Mangeshkar", "Mohit Chauhan",
            "Darshan Raval", "Vishal Mishra", "Armaan Malik", "Diljit Dosanjh", "Yo Yo Honey Singh",
            "Shankar Mahadevan", "Kumar Sanu", "Udit Narayan", "Alka Yagnik", "Tulsi Kumar", "B Praak",
        ),
        "tamil" to listOf(
            "Anirudh Ravichander", "A. R. Rahman", "Yuvan Shankar Raja", "Harris Jayaraj", "Sid Sriram",
            "Ilaiyaraaja", "G. V. Prakash Kumar", "D. Imman", "Santhosh Narayanan", "Dhee", "Shreya Ghoshal",
            "Haricharan", "Karthik", "Hariharan", "S. P. Balasubrahmanyam", "Chinmayi", "Andrea Jeremiah",
            "Vijay Antony", "Sam C. S.", "Hiphop Tamizha", "Jonita Gandhi", "Benny Dayal", "Nakul Abhyankar",
            "Sean Roldan",
        ),
        "telugu" to listOf(
            "Devi Sri Prasad", "S. S. Thaman", "A. R. Rahman", "Anirudh Ravichander", "Sid Sriram", "Armaan Malik",
            "M. M. Keeravani", "Mickey J. Meyer", "Anup Rubens", "Ghibran", "Shreya Ghoshal", "Karthik",
            "Haricharan", "Sunitha", "Rahul Sipligunj", "Mangli", "Geetha Madhuri", "Ramya Behara",
            "Dhanunjay", "Kaala Bhairava", "Hemachandra", "Nakash Aziz", "Sri Krishna", "Anurag Kulkarni",
        ),
        "kannada" to listOf(
            "Arjun Janya", "V. Harikrishna", "Ajaneesh Loknath", "Anirudh Ravichander", "Vijay Prakash",
            "Rajesh Krishnan", "Sanjith Hegde", "Shreya Ghoshal", "Armaan Malik", "Sonu Nigam",
            "Raghu Dixit", "Chandan Shetty", "Sid Sriram", "Karthik", "Haricharan", "Sadhu Kokila", "Hamsalekha",
            "Ravi Basrur", "Charan Raj", "Anuradha Bhat", "Supriya Lohith", "Vasuki Vaibhav", "Santhosh Venky",
            "Mangli",
        ),
        "punjabi" to listOf(
            "Diljit Dosanjh", "Sidhu Moose Wala", "AP Dhillon", "Karan Aujla", "Guru Randhawa", "B Praak",
            "Jass Manak", "Ammy Virk", "Gurdas Maan", "Harrdy Sandhu", "Jassie Gill", "Sharry Mann",
            "Hardy Sandhu", "Babbu Maan", "Amrinder Gill", "Mika Singh", "Yo Yo Honey Singh", "Badshah",
            "Jazzy B", "Sukhe", "Neha Kakkar", "Shubh", "Gurnam Bhullar", "Kaka",
        ),
        "bengali" to listOf(
            "Arijit Singh", "Anupam Roy", "Shreya Ghoshal", "Kishore Kumar", "Hemanta Mukherjee",
            "Rupam Islam", "Nachiketa", "Lopamudra Mitra", "Shaan", "Armaan Malik", "Anindya Chatterjee",
            "Anirban Bhattacharya", "Raghab Chatterjee", "Somlata Acharyya Chowdhury", "Timir Biswas",
            "Debojit Saha", "Jeet Gannguli", "Prasen", "Arnab", "Iman Chakraborty", "Nigam", "Kunal Ganjawala",
            "Rabindra Sangeet", "Pritam",
        ),
        "korean" to listOf(
            "BTS", "BLACKPINK", "NewJeans", "Stray Kids", "TWICE", "SEVENTEEN", "IVE", "aespa", "EXO",
            "Jungkook", "IU", "LE SSERAFIM", "ENHYPEN", "Red Velvet", "TXT", "G-DRAGON", "PSY", "V", "Jimin",
            "ITZY", "ATEEZ", "NCT 127", "Taeyeon", "Jennie",
        ),
        "spanish" to listOf(
            "Bad Bunny", "Shakira", "J Balvin", "Karol G", "Daddy Yankee", "Rosal\u00eda", "Maluma", "Ozuna",
            "Peso Pluma", "Feid", "Anuel AA", "Enrique Iglesias", "Luis Fonsi", "Camila Cabello", "Rauw Alejandro",
            "Sebasti\u00e1n Yatra", "Becky G", "Nicky Jam", "Myke Towers", "Natti Natasha", "Manuel Turizo",
            "Bizarrap", "Quevedo", "Jhay Cortez",
        ),
        "japanese" to listOf(
            "YOASOBI", "Kenshi Yonezu", "Official HIGE DANdism", "Ado", "LiSA", "Aimer", "Fujii Kaze",
            "King Gnu", "RADWIMPS", "Eve", "Hikaru Utada", "Mrs. GREEN APPLE", "Yorushika", "ONE OK ROCK",
            "BABYMETAL", "Perfume", "Vaundy", "back number", "Ayase", "Reol", "Kana-Boon", "Zutomayo",
            "milet", "Sakanaction",
        ),
    )

    fun forLanguage(id: String): List<String> = byLanguage[id] ?: byLanguage.getValue("english")
}
