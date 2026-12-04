package com.example.reader

import com.example.data.local.BookEntity

/**
 * Filters out Quran and Islamic/Muslim books or audiobooks from remote catalogs,
 * cached Room lists, and search queries across English, Bengali, and Hindi scripts.
 */
object BookContentFilter {
  private val latinRegex =
    Regex(
      """\b(qur['’]?an|al[- ]?qur['’]?an|koran|al[- ]?koran|hadith|hadeeth|tafsir|tafseer|sunnah|sunna|islam|islamic|islamica|muslim|muslims|musalman|mussalman|mohammedan|muhammadan|muhammadism|mohammedanism|prophet muhammad|prophet mohammed|allah|sharia|shariah|fiqh|sahih bukhari|sahih muslim|seerah|sirah|caliphate|masjid|mosque|ramadan)\b""",
      RegexOption.IGNORE_CASE,
    )

  private val regionalTerms =
    listOf(
      "কোরআন",
      "কুরআন",
      "কোরান",
      "হাদিস",
      "তাফসির",
      "তাফসীর",
      "ইসলাম",
      "ইসলামিক",
      "ইসলামি",
      "মুসলিম",
      "মুসলমান",
      "সুন্নাহ",
      "নবী মুহাম্মদ",
      "রাসূল",
      "कुरान",
      "क़ुरआन",
      "क़ुरान",
      "हदीस",
      "तफ़सीर",
      "इस्लाम",
      "इस्लामिक",
      "मुस्लिम",
      "मुसलमान",
      "सुन्नत",
      "पैगंबर मुहम्मद",
    )

  fun isExcludedText(text: String?): Boolean {
    if (text.isNullOrBlank()) return false
    if (latinRegex.containsMatchIn(text)) return true
    return regionalTerms.any { term -> text.contains(term, ignoreCase = true) }
  }

  fun isExcludedMetadata(
    title: String?,
    author: String? = null,
    description: String? = null,
    subjects: List<String> = emptyList(),
    category: String? = null,
  ): Boolean {
    if (isExcludedText(title)) return true
    if (isExcludedText(author)) return true
    if (isExcludedText(description)) return true
    if (isExcludedText(category)) return true
    return subjects.any { isExcludedText(it) }
  }

  fun isExcludedBook(book: BookEntity): Boolean =
    isExcludedMetadata(
      title = book.title,
      author = book.author,
      description = book.description,
      category = book.category,
    )
}
