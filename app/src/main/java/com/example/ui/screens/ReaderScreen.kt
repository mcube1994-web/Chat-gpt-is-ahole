package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BookAnnotationEntity
import com.example.data.local.BookEntity
import com.example.data.local.MmsSettings
import com.example.data.local.ReaderTheme
import com.example.reader.EpubParser
import com.example.reader.ParsedBook
import com.example.reader.PdfPageRenderer
import com.example.tts.StoryVoiceEngine
import com.example.tts.StoryVoiceState
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
  book: BookEntity,
  settings: MmsSettings,
  storyVoiceState: StoryVoiceState,
  annotations: List<BookAnnotationEntity>,
  onBack: () -> Unit,
  onSaveProgress: (Int, Int, Int) -> Unit,
  onAddBookmark: (Int, Int, String) -> Unit,
  onAddHighlight: (Int, Int, String) -> Unit,
  onRetryDownload: (BookEntity) -> Unit,
  onUpdateSettings: ((MmsSettings) -> MmsSettings) -> Unit,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  val isPdf = book.format.equals("PDF", ignoreCase = true)

  var parsedBook by remember(book.id) { mutableStateOf<ParsedBook?>(null) }
  var currentChapterIndex by remember(book.id) { mutableIntStateOf(book.lastReadChapter.coerceAtLeast(0)) }

  var pdfRenderer by remember(book.id) { mutableStateOf<PdfPageRenderer?>(null) }
  var pdfPageCount by remember(book.id) { mutableIntStateOf(0) }
  var currentPdfPage by remember(book.id) { mutableIntStateOf(book.lastReadPage.coerceAtLeast(0)) }
  var currentPdfBitmap by remember(book.id) { mutableStateOf<Bitmap?>(null) }

  var isLoadingContent by remember(book.id, book.localFilePath) { mutableStateOf(true) }
  var readerError by remember(book.id, book.localFilePath) { mutableStateOf<String?>(null) }

  var showSettingsSheet by remember { mutableStateOf(false) }
  var showStoryVoiceSheet by remember { mutableStateOf(false) }
  var showSearchDialog by remember { mutableStateOf(false) }
  var showChaptersSheet by remember { mutableStateOf(false) }
  var inBookSearch by remember { mutableStateOf("") }

  // Load EPUB/TXT or PDF from localFilePath cleanly without ever hanging
  LaunchedEffect(book.id, book.localFilePath, book.format) {
    isLoadingContent = true
    readerError = null
    val path = book.localFilePath
    if (path.isNullOrBlank()) {
      isLoadingContent = false
      readerError = "This book hasn't finished downloading yet."
      return@LaunchedEffect
    }
    val file = File(path)
    if (!file.exists() || file.length() == 0L) {
      isLoadingContent = false
      readerError = "Book file is missing or empty on device storage."
      return@LaunchedEffect
    }

    if (isPdf) {
      val renderer = PdfPageRenderer(file)
      val openResult = renderer.openDetailed()
      if (openResult.pageCount <= 0) {
        renderer.close()
        pdfRenderer = null
        pdfPageCount = 0
        currentPdfBitmap = null
        readerError = openResult.errorMessage ?: "Unable to open this PDF document."
      } else {
        pdfRenderer = renderer
        pdfPageCount = openResult.pageCount
        val safePage = currentPdfPage.coerceIn(0, openResult.pageCount - 1)
        currentPdfPage = safePage
        val rendered = renderer.renderPage(safePage)
        currentPdfBitmap = rendered
        if (rendered == null) {
          readerError = "Failed to render PDF page ${safePage + 1}."
        }
      }
    } else {
      val parsed = EpubParser.parseBookFile(file, book.title)
      if (parsed.isFallbackError || parsed.chapters.isEmpty()) {
        parsedBook = null
        readerError = parsed.errorMessage ?: "No readable chapters found in this book."
      } else {
        parsedBook = parsed
      }
    }
    isLoadingContent = false
  }

  DisposableEffect(book.id) {
    onDispose {
      scope.launch { pdfRenderer?.close() }
    }
  }

  LaunchedEffect(currentPdfPage, pdfRenderer) {
    val r = pdfRenderer ?: return@LaunchedEffect
    if (pdfPageCount > 0) {
      currentPdfBitmap = r.renderPage(currentPdfPage)
      onSaveProgress(currentPdfPage, 0, pdfPageCount)
    }
  }

  val bgColor =
    when (settings.readerTheme) {
      ReaderTheme.MIDNIGHT -> Color(0xFF060911)
      ReaderTheme.DARK -> Color(0xFF141B29)
      ReaderTheme.SEPIA -> Color(0xFFF4ECD8)
      ReaderTheme.PAPER -> Color(0xFFFAFAFA)
    }
  val textColor =
    when (settings.readerTheme) {
      ReaderTheme.MIDNIGHT, ReaderTheme.DARK -> Color(0xFFE2E8F0)
      ReaderTheme.SEPIA -> Color(0xFF3E2F1E)
      ReaderTheme.PAPER -> Color(0xFF111827)
    }

  val fontFamily =
    when (settings.readerFontFamily) {
      "Serif" -> FontFamily.Serif
      "Mono" -> FontFamily.Monospace
      else -> FontFamily.SansSerif
    }

  val listState = rememberLazyListState()
  val isNarratingThisBook = storyVoiceState.bookId == book.id && (storyVoiceState.isSpeaking || storyVoiceState.isPaused)

  // Auto-scroll to highlighted paragraph while Story Voice reads
  LaunchedEffect(storyVoiceState.currentParagraphIndex, isNarratingThisBook) {
    if (isNarratingThisBook && storyVoiceState.chapterIndex == currentChapterIndex) {
      runCatching { listState.animateScrollToItem(storyVoiceState.currentParagraphIndex) }
    }
  }

  Column(modifier = modifier.fillMaxSize().background(bgColor)) {
    // Top Reader Bar
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = textColor)
      }
      Column(modifier = Modifier.weight(1f).clickable { showChaptersSheet = true }) {
        Text(book.title, style = MaterialTheme.typography.titleMedium, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val sub =
          if (isPdf) "PDF Page ${currentPdfPage + 1} / ${pdfPageCount.coerceAtLeast(1)}"
          else {
            val ch = parsedBook?.chapters?.getOrNull(currentChapterIndex)
            "${ch?.title ?: "Loading..."} (${currentChapterIndex + 1}/${parsedBook?.chapters?.size ?: 1})"
          }
        Text(sub, style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.7f), maxLines = 1)
      }
      if (!isPdf) {
        IconButton(onClick = { showSearchDialog = true }) {
          Icon(Icons.Rounded.Search, contentDescription = "Search inside book", tint = textColor)
        }
      }
      IconButton(onClick = {
        val snippet =
          if (isPdf) "PDF Page ${currentPdfPage + 1}"
          else parsedBook?.chapters?.getOrNull(currentChapterIndex)?.paragraphs?.firstOrNull() ?: book.title
        onAddBookmark(currentChapterIndex, currentPdfPage, snippet)
      }) {
        Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Bookmark", tint = textColor)
      }
      IconButton(onClick = { showSettingsSheet = true }) {
        Icon(Icons.Rounded.FormatSize, contentDescription = "Typography & Theme", tint = textColor)
      }
      IconButton(onClick = { showStoryVoiceSheet = true }, modifier = Modifier.testTag("reader_story_voice_btn")) {
        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "MMS Story Voice", tint = MaterialTheme.colorScheme.primary)
      }
    }

    // Progress Bar
    val progress =
      if (isPdf) {
        if (pdfPageCount > 0) (currentPdfPage + 1f) / pdfPageCount else 0f
      } else {
        val chCount = parsedBook?.chapters?.size ?: 1
        (currentChapterIndex + 1f) / chCount.coerceAtLeast(1)
      }
    LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(3.dp))

    // Reader Body
    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      when {
        isLoadingContent -> {
          Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator()
            Text("Opening ${book.format} book...", style = MaterialTheme.typography.bodySmall, color = textColor)
          }
        }
        readerError != null -> {
          Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Text("Unable to Open Book", style = MaterialTheme.typography.titleMedium)
              Text(
                readerError ?: "Could not load book content.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (book.downloadUrl != null || !book.isDownloaded) {
                  Button(onClick = { onRetryDownload(book) }) {
                    Text("Download & Open")
                  }
                }
                OutlinedButton(onClick = onBack) {
                  Text("Back to Books")
                }
              }
            }
          }
        }
        isPdf -> {
          val bmp = currentPdfBitmap
          if (bmp == null) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
          } else {
            val invertFilter =
              if (settings.readerTheme == ReaderTheme.MIDNIGHT || settings.readerTheme == ReaderTheme.DARK) {
                ColorFilter.colorMatrix(
                  ColorMatrix(
                    floatArrayOf(
                      -1f, 0f, 0f, 0f, 255f,
                      0f, -1f, 0f, 0f, 255f,
                      0f, 0f, -1f, 0f, 255f,
                      0f, 0f, 0f, 1f, 0f,
                    )
                  )
                )
              } else null

            Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
              Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "PDF Page ${currentPdfPage + 1}",
                contentScale = ContentScale.Fit,
                colorFilter = invertFilter,
                modifier = Modifier.weight(1f).fillMaxWidth(),
              )
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(
                  onClick = { if (currentPdfPage > 0) currentPdfPage-- },
                  enabled = currentPdfPage > 0,
                ) { Text("Prev Page") }
                Text("${currentPdfPage + 1} / $pdfPageCount", color = textColor, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.CenterVertically))
                Button(
                  onClick = { if (currentPdfPage < pdfPageCount - 1) currentPdfPage++ },
                  enabled = currentPdfPage < pdfPageCount - 1,
                ) { Text("Next Page") }
              }
            }
          }
        }
        else -> {
          val pb = parsedBook
          if (pb == null || pb.chapters.isEmpty()) {
            Text(
              "No readable chapters available.",
              color = textColor,
              modifier = Modifier.align(Alignment.Center),
            )
          } else {
            val safeChap = currentChapterIndex.coerceIn(0, (pb.chapters.size - 1).coerceAtLeast(0))
            val chapter = pb.chapters[safeChap]

            LaunchedEffect(safeChap) {
              onSaveProgress(0, safeChap, pb.chapters.size)
            }

          LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            item {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(chapter.title, style = MaterialTheme.typography.headlineSmall, color = textColor, modifier = Modifier.weight(1f))
                Button(
                  onClick = {
                    StoryVoiceEngine.loadChapterAndSpeak(
                      bookId = book.id,
                      bookTitle = book.title,
                      chapterTitle = chapter.title,
                      chapterIndex = safeChap,
                      paragraphs = chapter.paragraphs,
                      startParagraph = 0,
                      languageHint = book.language,
                    )
                  },
                ) {
                  Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null)
                  Spacer(Modifier.width(6.dp))
                  Text("Listen")
                }
              }
            }

            itemsIndexed(chapter.paragraphs) { pIdx, para ->
              val isSpokenNow = isNarratingThisBook && storyVoiceState.chapterIndex == safeChap && storyVoiceState.currentParagraphIndex == pIdx
              val isHighlighted = annotations.any { it.isHighlight && it.chapterIndex == safeChap && it.pageOrParagraphIndex == pIdx }

              val paraBg =
                when {
                  isSpokenNow -> MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                  isHighlighted -> Color(0xFFF59E0B).copy(alpha = 0.22f)
                  else -> Color.Transparent
                }

              Text(
                text = para,
                color = textColor,
                fontFamily = fontFamily,
                fontSize = settings.readerFontSizeSp.sp,
                lineHeight = (settings.readerFontSizeSp * 1.55f).sp,
                modifier =
                  Modifier.fillMaxWidth()
                    .background(paraBg, RoundedCornerShape(10.dp))
                    .clickable {
                      // Tap any paragraph to either highlight or start Story Voice from that line
                      onAddHighlight(safeChap, pIdx, para)
                      StoryVoiceEngine.loadChapterAndSpeak(
                        bookId = book.id,
                        bookTitle = book.title,
                        chapterTitle = chapter.title,
                        chapterIndex = safeChap,
                        paragraphs = chapter.paragraphs,
                        startParagraph = pIdx,
                        languageHint = book.language,
                      )
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
              )
            }

            item {
              Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(
                  onClick = { if (safeChap > 0) currentChapterIndex = safeChap - 1 },
                  enabled = safeChap > 0,
                ) { Text("Prev Chapter") }
                Button(
                  onClick = { if (safeChap < pb.chapters.lastIndex) currentChapterIndex = safeChap + 1 },
                  enabled = safeChap < pb.chapters.lastIndex,
                ) { Text("Next Chapter") }
              }
            }
          }
        }
      }
    }
  }

    // Inline Story Voice Controls Bar when active
    if (isNarratingThisBook) {
      Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = { StoryVoiceEngine.previousParagraph() }) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Paragraph")
          }
          IconButton(onClick = { StoryVoiceEngine.togglePlayPause() }) {
            Icon(if (storyVoiceState.isSpeaking) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play/Pause")
          }
          IconButton(onClick = { StoryVoiceEngine.nextParagraph() }) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next Paragraph")
          }
          Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(
              "Story Voice • ${storyVoiceState.activeLanguage} • ${String.format("%.2fx", storyVoiceState.speechRate)}",
              style = MaterialTheme.typography.labelMedium,
              maxLines = 1,
            )
            Text(
              "Paragraph ${storyVoiceState.currentParagraphIndex + 1} / ${storyVoiceState.paragraphs.size.coerceAtLeast(1)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = { StoryVoiceEngine.stop() }) {
            Icon(Icons.Rounded.Stop, contentDescription = "Stop")
          }
        }
      }
    }
  }

  // Reader Typography & Theme Sheet
  if (showSettingsSheet) {
    ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Reader Appearance", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ReaderTheme.entries.forEach { t ->
            FilterChip(
              selected = settings.readerTheme == t,
              onClick = { onUpdateSettings { it.copy(readerTheme = t) } },
              label = { Text(t.label) },
            )
          }
        }
        Text("Font Size: ${settings.readerFontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = settings.readerFontSizeSp,
          onValueChange = { s -> onUpdateSettings { it.copy(readerFontSizeSp = s) } },
          valueRange = 13f..28f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("Sans", "Serif", "Mono").forEach { fam ->
            FilterChip(
              selected = settings.readerFontFamily == fam,
              onClick = { onUpdateSettings { it.copy(readerFontFamily = fam) } },
              label = { Text(fam) },
            )
          }
        }
      }
    }
  }

  // MMS Story Voice Natural TTS Control Sheet
  if (showStoryVoiceSheet) {
    ModalBottomSheet(onDismissRequest = { showStoryVoiceSheet = false }) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("MMS Story Voice (Natural Narrator)", style = MaterialTheme.typography.titleLarge)
        Text(storyVoiceState.voiceQualityHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)

        Text("Speed: ${String.format("%.2fx", storyVoiceState.speechRate)}", style = MaterialTheme.typography.labelMedium)
        Slider(
          value = storyVoiceState.speechRate,
          onValueChange = { r ->
            StoryVoiceEngine.setSpeechRate(r)
            onUpdateSettings { it.copy(ttsSpeechRate = r) }
          },
          valueRange = 0.65f..1.65f,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          Button(
            onClick = {
              val ch = parsedBook?.chapters?.getOrNull(currentChapterIndex)
              if (ch != null) {
                StoryVoiceEngine.loadChapterAndSpeak(
                  bookId = book.id,
                  bookTitle = book.title,
                  chapterTitle = ch.title,
                  chapterIndex = currentChapterIndex,
                  paragraphs = ch.paragraphs,
                  startParagraph = 0,
                  languageHint = book.language,
                )
              }
            },
            enabled = !isPdf && parsedBook != null,
            modifier = Modifier.weight(1f),
          ) { Text("Read Chapter") }

          OutlinedButton(
            onClick = { StoryVoiceEngine.cacheCurrentChapterToAudioFile() },
            enabled = !isPdf && storyVoiceState.paragraphs.isNotEmpty() && !storyVoiceState.isCachingOffline,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Rounded.DownloadDone, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(if (storyVoiceState.isCachingOffline) "Saving..." else "Cache Audio")
          }
        }

        if (storyVoiceState.cachedAudioPath != null) {
          Text("Cached offline audio: ${storyVoiceState.cachedAudioPath}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }

        Text("Available Bengali / Hindi / English Voices", style = MaterialTheme.typography.titleMedium)
        LazyColumn(modifier = Modifier.height(180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          itemsIndexed(storyVoiceState.availableVoices) { _, voice ->
            val selected = voice.name == storyVoiceState.selectedVoiceName
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().clickable {
                StoryVoiceEngine.selectVoice(voice.name)
                onUpdateSettings { it.copy(ttsPreferredVoiceName = voice.name) }
              },
            ) {
              Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                  Text("${voice.languageLabel} • ${voice.qualityLabel}", style = MaterialTheme.typography.labelMedium)
                  Text(voice.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }
          }
        }
      }
    }
  }

  // Chapters & Bookmarks Sheet
  if (showChaptersSheet) {
    ModalBottomSheet(onDismissRequest = { showChaptersSheet = false }) {
      Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Chapters & Bookmarks", style = MaterialTheme.typography.titleLarge)
        if (annotations.isNotEmpty()) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Bookmarks, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            Text("Saved Marks (${annotations.size})", style = MaterialTheme.typography.titleMedium)
          }
          annotations.take(4).forEach { ann ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().clickable {
                currentChapterIndex = ann.chapterIndex
                if (isPdf) currentPdfPage = ann.pageOrParagraphIndex
                showChaptersSheet = false
              },
            ) {
              Text(ann.snippet, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
            }
          }
        }
        val chapters = parsedBook?.chapters.orEmpty()
        LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          itemsIndexed(chapters) { idx, ch ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (idx == currentChapterIndex) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().clickable {
                currentChapterIndex = idx
                showChaptersSheet = false
              },
            ) {
              Text(ch.title, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
            }
          }
        }
      }
    }
  }

  // Search Inside Book
  if (showSearchDialog) {
    val hits =
      remember(inBookSearch, parsedBook) {
        if (inBookSearch.length < 2) emptyList()
        else parsedBook?.chapters.orEmpty().flatMap { ch ->
          ch.paragraphs.mapIndexedNotNull { pIdx, text ->
            if (text.contains(inBookSearch, ignoreCase = true)) Triple(ch.index, pIdx, text) else null
          }
        }.take(12)
      }
    AlertDialog(
      onDismissRequest = { showSearchDialog = false },
      title = { Text("Search Inside Book") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = inBookSearch,
            onValueChange = { inBookSearch = it },
            label = { Text("Word or phrase...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          hits.forEach { (chIdx, _, text) ->
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().clickable {
                currentChapterIndex = chIdx
                showSearchDialog = false
              },
            ) {
              Text("Ch ${chIdx + 1}: $text", maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showSearchDialog = false }) { Text("Close") } },
    )
  }
}
