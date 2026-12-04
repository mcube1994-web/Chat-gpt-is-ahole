package com.example

import com.example.reader.EpubParser
import com.example.reader.StarterClassicsCatalog
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EpubParserTest {
  @Test
  fun parsePlainText_detectsChaptersAndParagraphs() = runTest {
    val tmp = File.createTempFile("mms_test_book", ".txt")
    try {
      tmp.writeText(
        """
        Chapter I. Dawn

        First paragraph of the first chapter.

        Second paragraph continues smoothly.

        Chapter II. Noon

        Another chapter begins cleanly here.
        """.trimIndent(),
        Charsets.UTF_8,
      )
      val parsed = EpubParser.parseBookFile(tmp, "Test Book")
      assertFalse(parsed.isFallbackError)
      assertTrue("Expected 2 chapters, got ${parsed.chapters.size}", parsed.chapters.size == 2)
      assertTrue(parsed.chapters[0].paragraphs.isNotEmpty())
      assertTrue(parsed.chapters[1].title.contains("Chapter II"))
    } finally {
      tmp.delete()
    }
  }

  @Test
  fun parseMinimalEpub_readsOpfAndNormalizedChapterPaths() = runTest {
    val tmp = File.createTempFile("mms_test_epub", ".epub")
    try {
      val baos = ByteArrayOutputStream()
      ZipOutputStream(baos).use { zip ->
        zip.putNextEntry(ZipEntry("META-INF/container.xml"))
        zip.write(
          """<?xml version="1.0"?><container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>"""
            .toByteArray()
        )
        zip.closeEntry()

        zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
        zip.write(
          """<?xml version="1.0"?><package><manifest><item id="c1" href="text/ch%201.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c1"/></spine></package>"""
            .toByteArray()
        )
        zip.closeEntry()

        zip.putNextEntry(ZipEntry("OEBPS/text/ch 1.xhtml"))
        zip.write(
          """<html><body><h1>Opening Act</h1><p>Real EPUB chapter text loaded properly.</p></body></html>"""
            .toByteArray()
        )
        zip.closeEntry()
      }
      tmp.writeBytes(baos.toByteArray())

      val parsed = EpubParser.parseBookFile(tmp, "EPUB Test")
      assertFalse("EPUB parse should succeed: ${parsed.errorMessage}", parsed.isFallbackError)
      assertTrue(parsed.chapters.isNotEmpty())
      assertTrue(parsed.chapters.first().paragraphs.any { it.contains("Real EPUB chapter text") })
    } finally {
      tmp.delete()
    }
  }

  @Test
  fun starterClassics_coverBengaliHindiEnglish() {
    assertTrue(StarterClassicsCatalog.starterBooksForSection("Bengali Books").isNotEmpty())
    assertTrue(StarterClassicsCatalog.starterBooksForSection("Hindi Books").isNotEmpty())
    assertTrue(StarterClassicsCatalog.starterBooksForSection("Trending Books").isNotEmpty())
  }

  @Test
  fun starterClassics_coverMahabharataAndPuranasWithBanglishSearch() = runTest {
    val epics = StarterClassicsCatalog.starterBooksForSection("Mahabharata & Epics")
    assertTrue(epics.any { it.id == "starter_mahabharata_bn" })
    assertTrue(epics.any { it.id == "starter_mahabharata_hi" })
    assertTrue(epics.any { it.id == "starter_mahabharata_en" })

    val puranas = StarterClassicsCatalog.starterBooksForSection("Puranas & Pauranik")
    assertTrue(puranas.any { it.id == "starter_puranas_bn" })
    assertTrue(puranas.any { it.id == "starter_puranas_hi" })
    assertTrue(puranas.any { it.id == "starter_vishnu_purana_en" })

    val banglishMahabharat = StarterClassicsCatalog.starterBooksForSection("Trending Books", "Mahavarat")
    assertTrue(banglishMahabharat.any { it.id == "starter_mahabharata_bn" })

    val banglishPuran = StarterClassicsCatalog.starterBooksForSection("Trending Books", "pouranik purans")
    assertTrue(banglishPuran.any { it.id == "starter_puranas_bn" })

    val tmp = File.createTempFile("mms_mahabharata_bn", ".txt")
    try {
      assertTrue(StarterClassicsCatalog.materializeStarterContent("starter_mahabharata_bn", tmp))
      val parsed = EpubParser.parseBookFile(tmp, "মহাভারত")
      assertFalse(parsed.isFallbackError)
      assertTrue("Expected >= 3 Bengali chapters, got ${parsed.chapters.size}", parsed.chapters.size >= 3)
    } finally {
      tmp.delete()
    }
  }

  @Test
  fun contentFilter_excludesQuranAndMuslimBooksWhileKeepingEpicsAndPuranas() {
    assertTrue(com.example.reader.BookContentFilter.isExcludedMetadata("The Holy Quran", "Abdullah Yusuf Ali"))
    assertTrue(com.example.reader.BookContentFilter.isExcludedMetadata("The Koran", "George Sale"))
    assertTrue(com.example.reader.BookContentFilter.isExcludedMetadata("Sahih Bukhari Hadith Collection"))
    assertTrue(com.example.reader.BookContentFilter.isExcludedMetadata("পবিত্র কুরআন ও তাফসির"))
    assertTrue(com.example.reader.BookContentFilter.isExcludedMetadata("इस्लाम और मुस्लिम इतिहास"))
    assertTrue(com.example.reader.BookContentFilter.isExcludedMetadata("History of Islam", subjects = listOf("Islamic culture")))

    assertFalse(com.example.reader.BookContentFilter.isExcludedMetadata("The Mahabharata", "Kisari Mohan Ganguli"))
    assertFalse(com.example.reader.BookContentFilter.isExcludedMetadata("The Vishnu Purana", "H. H. Wilson"))
    assertFalse(com.example.reader.BookContentFilter.isExcludedMetadata("গীতাঞ্জলি — নির্বাচিত কবিতা", "রবীন্দ্রনাথ ঠাকুর"))
    assertFalse(com.example.reader.BookContentFilter.isExcludedMetadata("The Adventures of Sherlock Holmes", "Arthur Conan Doyle"))
  }
}
