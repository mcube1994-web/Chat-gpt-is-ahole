package com.example.reader

import android.text.Html
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.StringReader
import java.net.URLDecoder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

data class BookChapter(
  val index: Int,
  val title: String,
  val paragraphs: List<String>,
)

data class ParsedBook(
  val title: String,
  val chapters: List<BookChapter>,
  val isFallbackError: Boolean = false,
  val errorMessage: String? = null,
)

object EpubParser {
  suspend fun parseBookFile(file: File, fallbackTitle: String): ParsedBook =
    withContext(Dispatchers.IO) {
      if (!file.exists() || file.length() == 0L) {
        return@withContext ParsedBook(
          title = fallbackTitle,
          chapters = emptyList(),
          isFallbackError = true,
          errorMessage = "Book file not found or empty on device.",
        )
      }

      // Sniff first bytes so mislabeled TXT/HTML/EPUB files still parse cleanly
      val headerBytes = ByteArray(16)
      val readCount = runCatching {
        file.inputStream().use { it.read(headerBytes) }
      }.getOrDefault(0)
      val isZip = readCount >= 2 && headerBytes[0] == 0x50.toByte() && headerBytes[1] == 0x4B.toByte()

      if (file.extension.equals("txt", ignoreCase = true) || !isZip) {
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrElse {
          return@withContext ParsedBook(
            title = fallbackTitle,
            chapters = emptyList(),
            isFallbackError = true,
            errorMessage = "Unable to read text file: ${it.localizedMessage}",
          )
        }
        val trimmed = raw.trimStart()
        return@withContext if (trimmed.startsWith("<html", true) || trimmed.startsWith("<!doctype", true)) {
          val (title, paras) = extractHtmlChapter(raw, fallbackTitle)
          if (paras.isEmpty()) {
            ParsedBook(fallbackTitle, emptyList(), isFallbackError = true, errorMessage = "Downloaded page had no readable book text.")
          } else {
            ParsedBook(fallbackTitle, paras.chunked(30).mapIndexed { i, chunk ->
              BookChapter(i, if (i == 0) title else "Section ${i + 1}", chunk)
            })
          }
        } else {
          parsePlainText(raw, fallbackTitle)
        }
      }

      runCatching {
        ZipFile(file).use { zip ->
          val entriesByLowerName = mutableMapOf<String, ZipEntry>()
          val allEntries = mutableListOf<ZipEntry>()
          val enumeration = zip.entries()
          while (enumeration.hasMoreElements()) {
            val e = enumeration.nextElement()
            if (!e.isDirectory) {
              allEntries.add(e)
              entriesByLowerName[normalizeZipPath(e.name).lowercase()] = e
            }
          }

          // 1. Locate OPF path via META-INF/container.xml
          val containerEntry = entriesByLowerName["meta-inf/container.xml"]
          val opfPath =
            if (containerEntry != null) {
              val xml = zip.getInputStream(containerEntry).bufferedReader(Charsets.UTF_8).readText()
              extractRootFilePath(xml)
            } else null

          val opfEntry =
            opfPath?.let { entriesByLowerName[normalizeZipPath(it).lowercase()] }
              ?: allEntries.firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }

          val baseDir = opfEntry?.name?.substringBeforeLast('/', "")?.let { if (it.isEmpty()) "" else "$it/" } ?: ""

          val spinePaths =
            if (opfEntry != null) {
              val opfXml = zip.getInputStream(opfEntry).bufferedReader(Charsets.UTF_8).readText()
              parseOpfSpinePaths(opfXml, baseDir)
            } else {
              emptyList()
            }

          val chapters = mutableListOf<BookChapter>()
          val visitedEntries = mutableSetOf<String>()

          fun readEntryAsChapter(entry: ZipEntry) {
            if (!visitedEntries.add(entry.name)) return
            val html = runCatching { zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText() }.getOrNull() ?: return
            val (chTitle, paras) = extractHtmlChapter(html, "Chapter ${chapters.size + 1}")
            // Skip tiny cover/nav-only pages if better content exists, or keep concise chapters
            if (paras.isNotEmpty()) {
              chapters.add(BookChapter(chapters.size, chTitle, paras))
            }
          }

          spinePaths.forEach { rawPath ->
            val clean = normalizeZipPath(rawPath)
            val entry =
              zip.getEntry(clean)
                ?: zip.getEntry(clean.removePrefix("/"))
                ?: entriesByLowerName[clean.lowercase()]
                ?: entriesByLowerName[clean.removePrefix("/").lowercase()]
            if (entry != null) {
              readEntryAsChapter(entry)
            }
          }

          // Fallback: if spine didn't yield chapters (e.g. non-standard EPUB OPF paths), scan HTML/XHTML entries directly
          if (chapters.isEmpty()) {
            allEntries
              .filter { e ->
                val lower = e.name.lowercase()
                (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xml")) &&
                  !lower.contains("nav.") &&
                  !lower.contains("toc.") &&
                  !lower.endsWith("container.xml")
              }
              .sortedBy { it.name }
              .forEach { entry -> readEntryAsChapter(entry) }
          }

          if (chapters.isEmpty()) {
            ParsedBook(
              title = fallbackTitle,
              chapters = emptyList(),
              isFallbackError = true,
              errorMessage = "No readable text chapters were found in this EPUB.",
            )
          } else {
            ParsedBook(fallbackTitle, chapters)
          }
        }
      }.getOrElse { err ->
        ParsedBook(
          title = fallbackTitle,
          chapters = emptyList(),
          isFallbackError = true,
          errorMessage = "Unable to parse EPUB: ${err.localizedMessage}",
        )
      }
    }

  private fun normalizeZipPath(path: String): String {
    val decoded = runCatching { URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
    val parts = decoded.replace('\\', '/').split('/')
    val stack = mutableListOf<String>()
    for (p in parts) {
      when {
        p.isEmpty() || p == "." -> Unit
        p == ".." -> if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        else -> stack.add(p)
      }
    }
    return stack.joinToString("/")
  }

  private fun parsePlainText(raw: String, fallbackTitle: String): ParsedBook {
    val cleanedRaw = raw.removePrefix("\uFEFF").replace("\r\n", "\n")
    // Split paragraphs on blank lines; if single-newline wrapped, split lines gracefully
    val rawParas =
      cleanedRaw
        .split(Regex("\n{2,}"))
        .map { it.replace("\n", " ").replace(Regex("\\s+"), " ").trim() }
        .filter { it.length > 1 }
        .let { blocks ->
          if (blocks.size <= 2 && cleanedRaw.length > 1200) {
            cleanedRaw.split('\n').map { it.trim() }.filter { it.length > 1 }
          } else blocks
        }

    if (rawParas.isEmpty()) {
      return ParsedBook(
        title = fallbackTitle,
        chapters = emptyList(),
        isFallbackError = true,
        errorMessage = "Empty text document.",
      )
    }

    // Detect chapter headings if present; otherwise chunk into 25-paragraph sections
    val chapterHeadingRegex = Regex("^(CHAPTER|Chapter|PART|Part|BOOK|Book|PROLOGUE|EPILOGUE|অধ্যায়|अध्याय)\\b.*")
    val detected = mutableListOf<BookChapter>()
    var currentTitle = "Chapter 1"
    var currentBuffer = mutableListOf<String>()

    for (p in rawParas) {
      if (p.length < 72 && chapterHeadingRegex.matches(p) && currentBuffer.isNotEmpty()) {
        detected.add(BookChapter(detected.size, currentTitle, currentBuffer.toList()))
        currentTitle = p
        currentBuffer = mutableListOf()
      } else {
        currentBuffer.add(p)
      }
    }
    if (currentBuffer.isNotEmpty()) {
      detected.add(BookChapter(detected.size, currentTitle, currentBuffer.toList()))
    }

    val finalChapters =
      if (detected.size > 1) {
        detected
      } else {
        rawParas.chunked(25).mapIndexed { idx, chunk ->
          BookChapter(index = idx, title = "Chapter ${idx + 1}", paragraphs = chunk)
        }
      }
    return ParsedBook(fallbackTitle, finalChapters)
  }

  private fun extractRootFilePath(containerXml: String): String? {
    val factory = XmlPullParserFactory.newInstance()
    val parser = factory.newPullParser()
    parser.setInput(StringReader(containerXml))
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (event == XmlPullParser.START_TAG && parser.name.substringAfter(':') == "rootfile") {
        val fullPath = parser.getAttributeValue(null, "full-path")
        if (!fullPath.isNullOrBlank()) return fullPath
      }
      event = parser.next()
    }
    return null
  }

  private fun parseOpfSpinePaths(opfXml: String, baseDir: String): List<String> {
    val manifest = mutableMapOf<String, String>()
    val spineIds = mutableListOf<String>()
    val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
    val parser = factory.newPullParser()
    parser.setInput(StringReader(opfXml))
    var event = parser.eventType
    while (event != XmlPullParser.END_DOCUMENT) {
      if (event == XmlPullParser.START_TAG) {
        when (parser.name.substringAfter(':')) {
          "item" -> {
            val id = parser.getAttributeValue(null, "id")
            val href = parser.getAttributeValue(null, "href")
            val mediaType = parser.getAttributeValue(null, "media-type") ?: ""
            if (
              !id.isNullOrBlank() &&
              !href.isNullOrBlank() &&
              (mediaType.contains("html", true) ||
                href.endsWith(".html", true) ||
                href.endsWith(".xhtml", true) ||
                href.endsWith(".htm", true))
            ) {
              val cleanHref = href.substringBefore('#')
              manifest[id] = baseDir + cleanHref
            }
          }
          "itemref" -> {
            val idref = parser.getAttributeValue(null, "idref")
            if (!idref.isNullOrBlank()) spineIds.add(idref)
          }
        }
      }
      event = parser.next()
    }
    return spineIds.mapNotNull { manifest[it] }
  }

  private fun decodeHtml(snippet: String): String {
    val fromAndroid = runCatching { Html.fromHtml(snippet, Html.FROM_HTML_MODE_COMPACT)?.toString() }.getOrNull()
    if (!fromAndroid.isNullOrBlank()) return fromAndroid
    return snippet
      .replace(Regex("<[^>]+>"), " ")
      .replace("&nbsp;", " ")
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
  }

  private fun extractHtmlChapter(html: String, defaultTitle: String): Pair<String, List<String>> {
    val body =
      html
        .replace(Regex("(?is)<script.*?>.*?</script>"), " ")
        .replace(Regex("(?is)<style.*?>.*?</style>"), " ")
        .replace(Regex("(?is)<head.*?>.*?</head>"), " ")
    val hMatch = Regex("(?is)<h[1-4][^>]*>(.*?)</h[1-4]>").find(body)
    val heading =
      hMatch?.groupValues?.getOrNull(1)?.let {
        decodeHtml(it).trim()
      }?.takeIf { it.isNotBlank() && it.length < 80 } ?: defaultTitle

    val withBreaks =
      body
        .replace(Regex("(?i)</(p|div|h1|h2|h3|h4|h5|li|blockquote|br\\s*/?)>"), "\n\n")
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .let { decodeHtml(it) }

    val paras =
      withBreaks
        .split(Regex("\n+"))
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.length > 2 }

    return heading to paras
  }
}
