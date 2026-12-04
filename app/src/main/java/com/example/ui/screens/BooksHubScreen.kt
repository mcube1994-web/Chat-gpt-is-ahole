package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.BookEntity

private val EBOOK_SECTIONS = listOf(
  "Trending Books",
  "Popular Books",
  "Mahabharata & Epics",
  "Puranas & Pauranik",
  "Bengali Books",
  "Hindi Books",
  "English Books",
  "Novels",
  "Stories",
  "Mystery",
  "Romance",
  "Science Fiction",
  "Educational",
  "Children's Books",
  "Recently Read",
  "Downloaded Books",
)

private val AUDIOBOOK_SECTIONS = listOf(
  "Fiction",
  "Mahabharata & Epics",
  "Puranas & Mythology",
  "Mystery",
  "Thriller",
  "Children's Stories",
  "Bengali Audiobooks",
  "Hindi Audiobooks",
  "English Audiobooks",
)

@Composable
fun BooksHubScreen(
  startInAudiobooks: Boolean,
  selectedSection: String,
  onlineBooks: List<BookEntity>,
  downloadedBooks: List<BookEntity>,
  recentlyReadBooks: List<BookEntity>,
  audiobooks: List<BookEntity>,
  downloadProgress: Map<String, Float>,
  isLoading: Boolean,
  errorMessage: String? = null,
  onBack: () -> Unit,
  onSelectSection: (String, String) -> Unit,
  onSelectAudiobookGenre: (String, String) -> Unit,
  onDownloadBook: (BookEntity) -> Unit,
  onDeleteBook: (BookEntity) -> Unit,
  onOpenReader: (BookEntity) -> Unit,
  onPlayAudiobook: (BookEntity) -> Unit,
  onImportLocalBook: (Uri) -> Unit,
  modifier: Modifier = Modifier,
) {
  var activeTab by remember(startInAudiobooks) { mutableIntStateOf(if (startInAudiobooks) 1 else 0) }
  var searchQuery by remember { mutableStateOf("") }
  var selectedAudioGenre by remember { mutableStateOf("Fiction") }

  // Allow "*/*" so Android SAF never greys out .epub files whose MIME type is reported as octet-stream
  val bookPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) onImportLocalBook(uri)
    }

  Column(modifier = modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("eBooks & Audiobooks", style = MaterialTheme.typography.titleLarge)
        Text("EPUB • PDF • TXT • Story Voice TTS", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      OutlinedButton(
        onClick = { bookPicker.launch(arrayOf("*/*")) },
        modifier = Modifier.testTag("import_local_book_btn"),
      ) {
        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Import")
      }
    }

    TabRow(selectedTabIndex = activeTab) {
      Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("eBooks (EPUB/PDF/TXT)") })
      Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("Audiobooks") })
    }

    Spacer(Modifier.height(10.dp))

    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      placeholder = { Text(if (activeTab == 0) "Search Mahabharata, Puranas, Bengali, Hindi..." else "Search Mahabharata, Puranas, audiobooks...") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
      trailingIcon = {
        TextButton(onClick = {
          if (activeTab == 0) onSelectSection(selectedSection, searchQuery)
          else onSelectAudiobookGenre(selectedAudioGenre, searchQuery)
        }) { Text("Search") }
      },
      singleLine = true,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )

    Spacer(Modifier.height(10.dp))

    if (!errorMessage.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
      ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
          Text(errorMessage, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
          TextButton(onClick = {
            if (activeTab == 0) onSelectSection(selectedSection, searchQuery)
            else onSelectAudiobookGenre(selectedAudioGenre, searchQuery)
          }) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Retry")
          }
        }
      }
    }

    if (activeTab == 0) {
      LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(EBOOK_SECTIONS) { sec ->
          FilterChip(
            selected = selectedSection == sec,
            onClick = { onSelectSection(sec, searchQuery) },
            label = { Text(sec) },
          )
        }
      }

      val displayedBooks =
        when (selectedSection) {
          "Downloaded Books" -> downloadedBooks
          "Recently Read" -> recentlyReadBooks
          else -> onlineBooks
        }

      Spacer(Modifier.height(8.dp))
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        when {
          isLoading && displayedBooks.isEmpty() -> {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
          }
          displayedBooks.isEmpty() -> {
            Surface(
              shape = RoundedCornerShape(20.dp),
              color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
              modifier = Modifier.align(Alignment.Center).padding(24.dp),
            ) {
              Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                  text = if (selectedSection == "Downloaded Books") "No offline books saved yet" else "No books in $selectedSection yet",
                  style = MaterialTheme.typography.titleMedium,
                )
                Text(
                  text = "Browse Trending, Bengali or Hindi Classics, or import any EPUB / PDF / TXT file from your phone.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                  Button(onClick = { onSelectSection("Trending Books", "") }) {
                    Text("Browse Books")
                  }
                  OutlinedButton(onClick = { bookPicker.launch(arrayOf("*/*")) }) {
                    Text("Import File")
                  }
                }
              }
            }
          }
          else -> {
            LazyColumn(
              contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 175.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              items(displayedBooks, key = { it.id }) { book ->
                BookCatalogCard(
                  book = book,
                  progress = downloadProgress[book.id],
                  onDownload = { onDownloadBook(book) },
                  onDelete = { onDeleteBook(book) },
                  onRead = { onOpenReader(book) },
                  onListenTts = { onOpenReader(book) },
                )
              }
            }
          }
        }
      }
    } else {
      LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(AUDIOBOOK_SECTIONS) { genre ->
          FilterChip(
            selected = selectedAudioGenre == genre,
            onClick = {
              selectedAudioGenre = genre
              onSelectAudiobookGenre(genre, searchQuery)
            },
            label = { Text(genre) },
          )
        }
      }
      Spacer(Modifier.height(8.dp))
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        if (isLoading && audiobooks.isEmpty()) {
          CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else if (audiobooks.isEmpty()) {
          Column(
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
            Text("No audiobooks loaded for $selectedAudioGenre", style = MaterialTheme.typography.titleMedium)
            Button(onClick = { onSelectAudiobookGenre(selectedAudioGenre, searchQuery) }) { Text("Retry") }
          }
        } else {
          LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 175.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(audiobooks, key = { it.id }) { ab ->
              AudiobookCard(
                book = ab,
                progress = downloadProgress[ab.id],
                onDownload = { onDownloadBook(ab) },
                onPlay = { onPlayAudiobook(ab) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BookCatalogCard(
  book: BookEntity,
  progress: Float?,
  onDownload: () -> Unit,
  onDelete: () -> Unit,
  onRead: () -> Unit,
  onListenTts: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
          modifier = Modifier.width(72.dp).height(102.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          if (book.coverUrl != null) {
            AsyncImage(model = book.coverUrl, contentDescription = book.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
          } else {
            Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(32.dp))
          }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
          Text("${book.author} • ${book.language} • ${book.format}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
          Text(book.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
          Text(book.sourceLicense, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
      }

      if (progress != null) {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        Text("Preparing '${book.title}' (${(progress * 100).toInt()}%)...", style = MaterialTheme.typography.labelSmall)
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!book.isDownloaded) {
          Button(
            onClick = onRead,
            enabled = progress == null,
            modifier = Modifier.weight(1f).testTag("read_now_${book.id}"),
          ) {
            Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Read Now")
          }
          OutlinedButton(
            onClick = onDownload,
            enabled = progress == null,
            modifier = Modifier.weight(1f),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Save Offline")
          }
        } else {
          Button(onClick = onRead, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Read Offline")
          }
          OutlinedButton(onClick = onListenTts, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Story Voice")
          }
          IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove offline copy", tint = MaterialTheme.colorScheme.error)
          }
        }
      }
    }
  }
}

@Composable
private fun AudiobookCard(
  book: BookEntity,
  progress: Float?,
  onDownload: () -> Unit,
  onPlay: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(18.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
          modifier = Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          if (book.coverUrl != null) {
            AsyncImage(model = book.coverUrl, contentDescription = book.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
          } else {
            Icon(Icons.Rounded.Headphones, contentDescription = null)
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
          Text("${book.author} • ${book.language}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
          Text("Original Publisher/LibriVox Audiobook (Distinct from TTS)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
        }
      }
      if (progress != null) {
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onPlay, modifier = Modifier.weight(1f)) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = null)
          Spacer(Modifier.width(6.dp))
          Text(if (book.isDownloaded) "Play Offline" else "Stream Audiobook")
        }
        if (!book.isDownloaded) {
          OutlinedButton(onClick = onDownload, enabled = progress == null, modifier = Modifier.weight(1f)) {
            Icon(Icons.Rounded.Download, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Save Offline")
          }
        }
      }
    }
  }
}
