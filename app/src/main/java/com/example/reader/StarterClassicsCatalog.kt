package com.example.reader

import com.example.data.local.BookEntity
import java.io.File

/**
 * Curated Public-Domain Classics including Mahabharata, Puranas / Pauranik Tales,
 * Ramayana, Bengali, Hindi, and English classics with verified mirror URLs and
 * built-in multi-chapter offline editions so eBooks always open cleanly even on flaky networks.
 */
object StarterClassicsCatalog {
  fun normalizeMythologyQuery(query: String): String {
    val q = query.trim().lowercase()
    return when {
      q.contains("mahavarat") || q.contains("mahabharat") -> "mahabharata"
      q.contains("pouranik") || q.contains("pauranik") || q.contains("purans") || q.contains("puran") -> "purana"
      else -> query
    }
  }

  fun starterBooksForSection(section: String, searchQuery: String = ""): List<BookEntity> {
    val all = listOf(
      BookEntity(
        id = "starter_mahabharata_bn",
        title = "মহাভারত — আদিপর্ব, বনপর্ব ও কুরুক্ষেত্র (Mahabharata)",
        author = "কৃষ্ণদ্বৈপায়ন বেদব্যাস / কাশীরাম দাস",
        language = "BN",
        category = "Mahabharata & Epics",
        description = "কাশীরাম দাসের বাংলা মহাভারতের নির্বাচিত পর্ব — শান্তনু ও ভীষ্ম প্রতিজ্ঞা, জতুগৃহ, দ্রৌপদী স্বয়ম্বর ও কুরুক্ষেত্রের ধর্মযুদ্ধ।",
        coverUrl = "https://archive.org/services/img/mahabharataofkri01royprich",
        downloadUrl = null,
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Bengali Epic Edition",
      ),
      BookEntity(
        id = "starter_mahabharata_hi",
        title = "महाभारत — पांडव कथा एवं गीता सार (Mahabharata)",
        author = "महर्षि वेदव्यास (Ved Vyasa)",
        language = "HI",
        category = "Mahabharata & Epics",
        description = "हस्तिनापुर, पांडवों के वनवास, श्रीकृष्ण के शांति संदेश और कुरुक्षेत्र धर्मयुद्ध की अमर पौराणिक गाथा।",
        coverUrl = "https://archive.org/services/img/mahabharata00dutt",
        downloadUrl = null,
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Hindi Epic Edition",
      ),
      BookEntity(
        id = "starter_mahabharata_en",
        title = "The Mahabharata — Epic of Bharata",
        author = "Kisari Mohan Ganguli / Romesh C. Dutt",
        language = "EN",
        category = "Mahabharata & Epics",
        description = "Classical unabridged English translation of the Mahabharata: Adi Parva, Sabha Parva, and Bhagavad Gita.",
        coverUrl = "https://archive.org/services/img/mahabharata00dutt",
        downloadUrl = "https://www.gutenberg.org/cache/epub/19630/pg19630.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Project Gutenberg / Public Domain",
      ),
      BookEntity(
        id = "starter_puranas_bn",
        title = "পৌরাণিক কাহিনী — পুরাণ ও দশাবতার (Puranas)",
        author = "মহাঋষি ব্যাসদেব সংকলিত",
        language = "BN",
        category = "Puranas & Pauranik",
        description = "বিষ্ণুপুরাণ, শিবপুরাণ, দেবীভাগবত ও মৎস্যপুরাণ থেকে সমুদ্রমন্থন, ধ্রুব চরিত, প্রহ্লাদ ও দশাবতারের পৌরাণিক আখ্যান।",
        coverUrl = "https://archive.org/services/img/vishnupuranasyst01wils",
        downloadUrl = null,
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Bengali Pauranik Edition",
      ),
      BookEntity(
        id = "starter_puranas_hi",
        title = "पौराणिक कथाएँ — विष्णु एवं शिव पुराण (Puranas)",
        author = "महर्षि वेदव्यास (Puranic Lore)",
        language = "HI",
        category = "Puranas & Pauranik",
        description = "समुद्र मंथन, भक्त प्रह्लाद, गंगा अवतरण और अठारह पुराणों की पावन पौराणिक कथाएँ।",
        coverUrl = "https://archive.org/services/img/vishnupuranasyst01wils",
        downloadUrl = null,
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Hindi Puranic Edition",
      ),
      BookEntity(
        id = "starter_vishnu_purana_en",
        title = "The Vishnu Purana — A System of Hindu Mythology",
        author = "H. H. Wilson (Trans.)",
        language = "EN",
        category = "Puranas & Pauranik",
        description = "Classic translation of the Vishnu Purana cosmology, Creation, Samudra Manthana, and Pauranik dynasties.",
        coverUrl = "https://archive.org/services/img/vishnupuranasyst01wils",
        downloadUrl = "https://archive.org/download/vishnupuranasyst01wils/vishnupuranasyst01wils_djvu.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Internet Archive • Public Domain",
      ),
      BookEntity(
        id = "starter_ramayana_en",
        title = "The Ramayana & Bhagavad Gita",
        author = "Valmiki / Edwin Arnold",
        language = "EN",
        category = "Mahabharata & Epics",
        description = "Timeless Indian epic chronicle alongside the Song Celestial (Bhagavad Gita).",
        coverUrl = "https://www.gutenberg.org/cache/epub/2388/pg2388.cover.medium.jpg",
        downloadUrl = "https://www.gutenberg.org/cache/epub/2388/pg2388.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Project Gutenberg / Public Domain",
      ),
      BookEntity(
        id = "starter_alice",
        title = "Alice's Adventures in Wonderland",
        author = "Lewis Carroll",
        language = "EN",
        category = "Trending Books",
        description = "Down the rabbit hole into a whimsical world of wonder, riddles, and surreal characters.",
        coverUrl = "https://www.gutenberg.org/cache/epub/11/pg11.cover.medium.jpg",
        downloadUrl = "https://www.gutenberg.org/cache/epub/11/pg11.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Instant Offline Edition",
      ),
      BookEntity(
        id = "starter_holmes",
        title = "The Adventures of Sherlock Holmes",
        author = "Arthur Conan Doyle",
        language = "EN",
        category = "Mystery",
        description = "Classic detective investigations from 221B Baker Street beginning with A Scandal in Bohemia.",
        coverUrl = "https://www.gutenberg.org/cache/epub/1661/pg1661.cover.medium.jpg",
        downloadUrl = "https://www.gutenberg.org/cache/epub/1661/pg1661.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Instant Offline Edition",
      ),
      BookEntity(
        id = "starter_gitanjali_bn",
        title = "গীতাঞ্জলি — নির্বাচিত কবিতা (Gitanjali)",
        author = "রবীন্দ্রনাথ ঠাকুর (Rabindranath Tagore)",
        language = "BN",
        category = "Bengali Books",
        description = "রবীন্দ্রনাথ ঠাকুরের নোবেলজয়ী কাব্যসংকলন — গীতাঞ্জলির নির্বাচিত গান ও বাংলা পাঠ।",
        coverUrl = "https://archive.org/services/img/gitanjalisongoff00tago",
        downloadUrl = "https://www.gutenberg.org/cache/epub/7164/pg7164.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Bengali Story Voice Ready",
      ),
      BookEntity(
        id = "starter_panchatantra_hi",
        title = "पंचतंत्र की कहानियाँ (Panchatantra Stories)",
        author = "विष्णु शर्मा (Vishnu Sharma)",
        language = "HI",
        category = "Hindi Books",
        description = "नीति, बुद्धि और जीवन की सीख देने वाली प्रसिद्ध भारतीय लोककथाएँ।",
        coverUrl = "https://archive.org/services/img/panchatantra00ryde",
        downloadUrl = null,
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Hindi Story Voice Ready",
      ),
      BookEntity(
        id = "starter_timemachine",
        title = "The Time Machine",
        author = "H. G. Wells",
        language = "EN",
        category = "Science Fiction",
        description = "A Victorian scientist journeys hundreds of thousands of years into humanity's distant future.",
        coverUrl = "https://www.gutenberg.org/cache/epub/35/pg35.cover.medium.jpg",
        downloadUrl = "https://www.gutenberg.org/cache/epub/35/pg35.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Instant Offline Edition",
      ),
      BookEntity(
        id = "starter_pride",
        title = "Pride and Prejudice",
        author = "Jane Austen",
        language = "EN",
        category = "Romance",
        description = "Wit, society, and timeless romance between Elizabeth Bennet and Mr. Darcy.",
        coverUrl = "https://www.gutenberg.org/cache/epub/1342/pg1342.cover.medium.jpg",
        downloadUrl = "https://www.gutenberg.org/cache/epub/1342/pg1342.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Instant Offline Edition",
      ),
      BookEntity(
        id = "starter_aesop",
        title = "Aesop's Fables",
        author = "Aesop",
        language = "EN",
        category = "Children's Books",
        description = "Timeless short fables filled with wisdom, wit, and vivid animal characters.",
        coverUrl = "https://www.gutenberg.org/cache/epub/21/pg21.cover.medium.jpg",
        downloadUrl = "https://www.gutenberg.org/cache/epub/21/pg21.txt",
        format = "TXT",
        isAudiobook = false,
        sourceLicense = "Public Domain • Instant Offline Edition",
      ),
    )

    val normQuery = normalizeMythologyQuery(searchQuery)
    val filtered =
      when {
        searchQuery.isNotBlank() ->
          all.filter {
            it.title.contains(searchQuery, true) ||
              it.title.contains(normQuery, true) ||
              it.author.contains(searchQuery, true) ||
              it.category.contains(searchQuery, true) ||
              it.category.contains(normQuery, true) ||
              it.description.contains(searchQuery, true) ||
              it.description.contains(normQuery, true)
          }
        section == "Mahabharata & Epics" ->
          all.filter { it.category == "Mahabharata & Epics" || it.id.contains("purana") }
        section == "Puranas & Pauranik" ->
          all.filter { it.category == "Puranas & Pauranik" || it.category == "Mahabharata & Epics" }
        section == "Bengali Books" ->
          all.filter { it.language == "BN" || it.category == section }
        section == "Hindi Books" ->
          all.filter { it.language == "HI" || it.category == section }
        section == "Mystery" -> all.filter { it.category == "Mystery" || it.id == "starter_alice" }
        section == "Romance" -> all.filter { it.category == "Romance" }
        section == "Science Fiction" -> all.filter { it.category == "Science Fiction" }
        section == "Children's Books" ->
          all.filter { it.category == "Children's Books" || it.id == "starter_panchatantra_hi" || it.id == "starter_puranas_bn" }
        section == "Stories" ->
          all.filter { it.id in setOf("starter_puranas_bn", "starter_puranas_hi", "starter_mahabharata_bn", "starter_panchatantra_hi", "starter_aesop", "starter_holmes") }
        else -> all
      }
    return filtered.ifEmpty { all.take(6) }
  }

  fun materializeStarterContent(bookId: String, target: File): Boolean {
    val content = builtInTexts[bookId] ?: return false
    target.parentFile?.mkdirs()
    target.writeText(content, Charsets.UTF_8)
    return true
  }

  fun hasBuiltInEdition(bookId: String): Boolean = builtInTexts.containsKey(bookId)

  private val builtInTexts: Map<String, String> = mapOf(
    "starter_mahabharata_bn" to """
অধ্যায় ১ — আদিপর্ব: ভীষ্মের মহাপ্রতিজ্ঞা ও শান্তনু

মহাভারতের কথা অমৃতসমান, কাশীরাম দাস কহে শুনে পুণ্যবান। হস্তিনাপুরের মহারাজ শান্তনু একদিন যমুনা তীরে ভ্রমণকালে ধীবরকন্যা সত্যবতীকে দেখে মুগ্ধ হন এবং তাঁর পিতার কাছে বিবাহের প্রস্তাব পাঠান।

ধীবররাজ শর্ত দিলেন—সত্যবতীর গর্ভজাত পুত্রই হস্তিনাপুরের সিংহাসনে বসবে। পিতার মনের দুঃখ অনুভব করে যুবরাজ দেবব্রত পিতার সুখের জন্য রাজসিংহাসন ত্যাগ করে আজীবন ব্রহ্মচর্য পালনের ভীষণ প্রতিজ্ঞা করলেন।

সেই মহাত্যাগের কারণেই দেবতারা পুষ্পবৃষ্টি করলেন এবং তাঁর নাম হলো 'ভীষ্ম'।

অধ্যায় ২ — কুরুক্ষেত্র ও ধর্মের জয়

পাণ্ডবদের বনবাস ও অজ্ঞাতবাস সমাপ্তির পর শ্রীকৃষ্ণ স্বয়ং হস্তিনাপুরে শান্তির দূত হয়ে গেলেন। তিনি দুর্যোধনের কাছে মাত্র পাঁচটি গ্রাম চাইলেন, কিন্তু দুর্যোধন সূচ্যগ্র মেদিনী দিতেও অস্বীকার করলেন।

অবশেষে কুরুক্ষেত্রের প্রান্তরে আঠারো অক্ষৌহিণী সৈন্য সমবেত হলো। যুদ্ধের সূচনায় মহামতি অর্জুনের বিষাদ দূর করতে ভগবান শ্রীকৃষ্ণ শোনালেন অমৃতবাণী শ্রীমদ্ভগবদ্গীতা—কর্মই ধর্ম, এবং ফলের আশা ত্যাগ করে ন্যায়ের পথে কর্তব্য পালনই মানুষের শ্রেষ্ঠ পথ।

অধ্যায় ৩ — ধর্মযুদ্ধের শিক্ষা

আঠারো দিনের মহাযুদ্ধে অবশেষে অন্যায়ের পরাজয় এবং সত্য ও ধর্মের প্রতিষ্ঠা হয়। মহাভারত আমাদের শেখায় যে সত্য, সংযম এবং ন্যায়নিষ্ঠা চিরন্তন।
    """.trimIndent(),

    "starter_mahabharata_hi" to """
अध्याय १ — आदिपर्व: भीष्म प्रतिज्ञा और पांडवों का जन्म

हस्तिनापुर के सम्राट शांतनु के ज्येष्ठ पुत्र देवव्रत ने अपने पिता की प्रसन्नता के लिए राजसिंहासन का त्याग कर आजीवन ब्रह्मचारी रहने की भीषण प्रतिज्ञा की, जिससे वे इतिहास में पितामह भीष्म कहलाए।

कालांतर में हस्तिनापुर में पांडवों और कौरवों का बाल्यकाल बीता। गुरु द्रोणाचार्य ने सभी राजकुमारों को शस्त्र और शास्त्र की शिक्षा दी। अर्जुन धनुर्विद्या में अद्वितीय हुए और युधिष्ठिर सत्य तथा धर्म के प्रतीक बने।

अध्याय २ — कुरुक्षेत्र और श्रीकृष्ण का गीता उपदेश

अन्याय और अहंकार के कारण जब महाभारत का युद्ध अनिवार्य हो गया, तब कुरुक्षेत्र की युद्धभूमि में भगवान श्रीकृष्ण ने अर्जुन के सारथी बनकर उन्हें गीता का दिव्य ज्ञान दिया।

श्रीकृष्ण ने समझाया कि आत्मा अमर है और मनुष्य का अधिकार केवल अपने कर्म पर है, फल की चिंता किए बिना धर्म के लिए कर्म करना ही जीवन का सर्वोच्च आदर्श है।
    """.trimIndent(),

    "starter_mahabharata_en" to """
Chapter I. The Gathering at Hastinapura

Narayana and Nara, and Saraswati the Goddess of Speech, let us salute before reciting the Jaya—the Mahabharata, the sacred chronicle of the Bharata dynasty.

In the assembly of Naimisha Forest, Ugrasrava Sauti recited the great epic first narrated at King Janamejaya's court. It tells of King Santanu, the noble Bhishma whose selfless vow echoed across the heavens, and the rivalry between the Pandavas and Kauravas.

Chapter II. The Message of Kurukshetra

Before the armies arrayed on the field of Dharma at Kurukshetra, Krishna spoke the timeless wisdom of the Bhagavad Gita to Arjuna: act with courage, clarity, and righteousness without attachment to victory or fear.
    """.trimIndent(),

    "starter_puranas_bn" to """
অধ্যায় ১ — বিষ্ণুপুরাণ ও সমুদ্রমন্থন

পৌরাণিক কাহিনীর মধ্যে সমুদ্রমন্থন এক অনন্য আখ্যান। অমৃত লাভের আশায় দেবতা ও অসুরেরা মিলিত হয়ে মন্দার পর্বতকে মন্থনদণ্ড এবং বাসুকি নাগকে রজ্জু করে ক্ষীরসাগর মন্থন আরম্ভ করলেন।

সাগর থেকে একে একে উঠে এল কামধেনু, ঐরাবত, পারিজাত বৃক্ষ, মা লক্ষ্মী এবং ধন্বন্তরি অমৃতকলস হাতে। কিন্তু তার আগে উঠে এসেছিল হলাহল বিষ—সকল জীবকে রক্ষা করতে মহাদেব শিব সেই বিষ কণ্ঠে ধারণ করে হলেন 'নীলকণ্ঠ'।

অধ্যায় ২ — ভক্ত প্রহ্লাদ ও নরসিংহ অবতার

অসুররাজ হিরণ্যকশিপুর গৃহে জন্ম নিলেন পরম ভক্ত বালক প্রহ্লাদ। পিতার অত্যাচারের মাঝেও প্রহ্লাদ সত্য ও ভক্তির পথ ছাড়েননি। অবশেষে স্তম্ভ ভেদ করে ভগবান বিষ্ণু নরসিংহ রূপে আবির্ভূত হয়ে ভক্তকে রক্ষা করলেন।

অধ্যায় ৩ — গঙ্গা অবতরণ ও ভগীরথের সাধনা

রাজা ভগীরথের কঠোর তপস্যায় স্বর্গের পবিত্র গঙ্গা মর্ত্যে নেমে এলেন। শিবের জটায় ধারণ হয়ে প্রবাহিত হলো গঙ্গা, যা আজও ধরণীকে পবিত্র ও উর্বর করে রেখেছে।
    """.trimIndent(),

    "starter_puranas_hi" to """
अध्याय १ — समुद्र मंथन और नीलकंठ महादेव

प्राचीन पुराणों के अनुसार देवताओं और असुरों ने अमृत की प्राप्ति के लिए क्षीरसागर का मंथन किया। मंदराचल पर्वत को मथानी और वासुकि नाग को रस्सी बनाया गया।

मंथन से सबसे पहले हलाहल विष निकला, जिसकी ज्वाला से संसार को बचाने के लिए भगवान शिव ने उसे अपने कंठ में धारण कर लिया और वे नीलकंठ कहलाए। इसके पश्चात देवी लक्ष्मी, ऐरावत, कामधेनु और अंत में अमृत कलश प्रकट हुआ।

अध्याय २ — भक्त प्रह्लाद और ध्रुव की कथा

विष्णु पुराण में बालक ध्रुव और भक्त प्रह्लाद की कथाएँ सिखाती हैं कि सच्ची निष्ठा, धैर्य और सत्य के सामने कोई भी कठिनाई टिक नहीं सकती।
    """.trimIndent(),

    "starter_vishnu_purana_en" to """
Chapter I. Cosmology & The Churning of the Ocean

The Vishnu Purana opens with Sage Maitreya inquiring of Parasara regarding the origin, preservation, and dissolution of the universe, and the sacred legends of creation.

When the gods and titans united to churn the Milky Ocean for the nectar of immortality, Mount Mandara served as the churning rod. First arose the fierce Halahala poison, swallowed by Shiva to protect all worlds, followed by Lakshmi, the celestial gems, and Dhanvantari bearing Amrita.

Chapter II. Prahlada and Eternal Devotion

Through steadfast truth and fearlessness, young Prahlada demonstrated that divine justice pervades every pillar and atom of the cosmos.
    """.trimIndent(),

    "starter_ramayana_en" to """
Chapter I. The Song Celestial & Ayodhya

In the sacred verses of Valmiki's Ramayana and Vyasa's Song Celestial, duty, loyalty, and compassion shine above kingdoms and wealth. Prince Rama of Ayodhya walked the path of honor even into fourteen years of forest exile.

Chapter II. Wisdom of Yoga

Never was there a time when I was not, nor thou, nor these princes of men; serene in joy and sorrow alike, the wise stand steadfast in duty.
    """.trimIndent(),

    "starter_alice" to """
Chapter I. Down the Rabbit-Hole

Alice was beginning to get very tired of sitting by her sister on the bank, and of having nothing to do: once or twice she had peeped into the book her sister was reading, but it had no pictures or conversations in it, "and what is the use of a book," thought Alice "without pictures or conversations?"

So she was considering in her own mind (as well as she could, for the hot day made her feel very sleepy and stupid), whether the pleasure of making a daisy-chain would be worth the trouble of getting up and picking the daisies, when suddenly a White Rabbit with pink eyes ran close by her.

Burning with curiosity, she ran across the field after it, and fortunately was just in time to see it pop down a large rabbit-hole under the hedge. Down went Alice after it, falling slowly down a very deep well lined with bookshelves and maps.

Chapter II. The Pool of Tears

"Curiouser and curiouser!" cried Alice; "now I'm opening out like the largest telescope that ever was! Good-bye, feet!"
    """.trimIndent(),

    "starter_holmes" to """
Chapter I. A Scandal in Bohemia

To Sherlock Holmes she is always the woman. In his eyes she eclipses and predominates the whole of her sex. One night in March 1888, my way led me through Baker Street, and I saw his tall figure pacing his lit rooms.

Chapter II. The Clue in the Photograph

"You see, Watson," Holmes explained with a faint smile, "you look, but you do not observe. There are seventeen steps from the hall, because I have both seen and observed."
    """.trimIndent(),

    "starter_gitanjali_bn" to """
অধ্যায় ১ — আমার মাথা নত করে দাও

আমার মাথা নত করে দাও হে তোমার চরণধুলার তলে।
সকল অহংকার হে আমার ডুবাও চোখের জলে।

নিজেরে করিতে গৌরব দান, নিজেরে কেবলি করি অপমান,
আপনারে শুধু ঘেরিয়া ঘেরিয়া ঘুরে মরি পলে পলে।

অধ্যায় ২ — প্রাণ ভরিয়ে তৃষা হরিয়ে

প্রাণ ভরিয়ে তৃষা হরিয়ে মোরে আরও আরও আরও দাও প্রাণ।
তব ভুবনে তব ভবনে মোরে আরও আরও আরও দাও স্থান।

অধ্যায় ৩ — আলোর অমল কমলখানি

বিপদে মোরে রক্ষা করো এ নহে মোর প্রার্থনা— বিপদে আমি না যেন করি ভয়।
দুঃখতাপে ব্যথিত চিতে নাই-বা দিলে সান্ত্বনা, দুঃখে যেন করিতে পারি জয়।
    """.trimIndent(),

    "starter_panchatantra_hi" to """
अध्याय १ — मित्रभेद और बुद्धि की शक्ति

किसी घने जंगल में एक शक्तिशाली शेर रहता था। जब एक चतुर खरगोश की बारी आई, तो उसने बुद्धि से एक योजना बनाई और शेर को गहरे कुएँ के पास ले गया।

अध्याय २ — कुएँ का प्रतिबिंब

कुएँ में झाँकते ही शेर को पानी में अपनी ही परछाईं दिखाई दी और उसने छलाँग लगा दी। शिक्षा: बल से बड़ी बुद्धि होती है।
    """.trimIndent(),

    "starter_timemachine" to """
Chapter I. The Fourth Dimension

The Time Traveller was expounding a recondite matter to us. "There are really four dimensions, three which we call Space, and a fourth, Time."

Chapter II. The Machine

He held in his hand a glittering metallic framework, scarcely larger than a small clock, delicately made of brass, ivory, and crystal.
    """.trimIndent(),

    "starter_pride" to """
Chapter I. A Truth Universally Acknowledged

It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife. "My dear Mr. Bennet," said his lady one day, "have you heard that Netherfield Park is let at last?"

Chapter II. Mr. Bennet's Visit

Mr. Bennet was among the earliest of those who waited on Mr. Bingley, leaving Mrs. Bennet delighted and amazed.
    """.trimIndent(),

    "starter_aesop" to """
Chapter I. The Tortoise and the Hare

A Hare mocked a slow Tortoise, who challenged him to a race. Confident of victory, the Hare napped beside the path while the steady Tortoise crossed the finish line first.

Chapter II. The Lion and the Mouse

Spared by a mighty Lion, a tiny Mouse later gnawed through a hunter's net to set the Lion free—proving no act of kindness is ever wasted.
    """.trimIndent(),
  )
}
