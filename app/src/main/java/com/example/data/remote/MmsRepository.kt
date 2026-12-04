package com.example.data.remote

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.BookAnnotationEntity
import com.example.data.local.BookEntity
import com.example.data.local.MmsDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackCrossRef
import com.example.data.local.TrackEntity
import com.example.reader.BookContentFilter
import com.example.reader.StarterClassicsCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

class MmsRepository(
  private val context: Context,
  private val dao: MmsDao,
) {
  val offlineTracks: Flow<List<TrackEntity>> = dao.observeOfflineTracks()
  val onlineTracks: Flow<List<TrackEntity>> = dao.observeOnlineTracks()
  val favoriteTracks: Flow<List<TrackEntity>> = dao.observeFavoriteTracks()
  val recentlyPlayedTracks: Flow<List<TrackEntity>> = dao.observeRecentlyPlayedTracks()
  val playlists: Flow<List<PlaylistEntity>> = dao.observePlaylists()
  val allBooks: Flow<List<BookEntity>> =
    dao.observeAllBooks().map { list -> list.filterNot { BookContentFilter.isExcludedBook(it) } }
  val downloadedBooks: Flow<List<BookEntity>> =
    dao.observeDownloadedBooks().map { list -> list.filterNot { BookContentFilter.isExcludedBook(it) } }
  val recentlyReadBooks: Flow<List<BookEntity>> =
    dao.observeRecentlyReadBooks().map { list -> list.filterNot { BookContentFilter.isExcludedBook(it) } }

  fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>> = dao.observePlaylistTracks(playlistId)
  fun observeAnnotations(bookId: String): Flow<List<BookAnnotationEntity>> = dao.observeAnnotations(bookId)

  suspend fun markTrackPlayed(track: TrackEntity) {
    dao.upsertTrack(track.copy(lastPlayedAt = System.currentTimeMillis(), playCount = track.playCount + 1))
  }

  suspend fun toggleFavorite(trackId: String, favorite: Boolean) {
    dao.setTrackFavorite(trackId, favorite)
  }

  suspend fun createPlaylist(name: String, description: String = ""): Long =
    dao.insertPlaylist(PlaylistEntity(name = name, description = description))

  suspend fun addTrackToPlaylist(playlistId: Long, track: TrackEntity) {
    dao.upsertTrack(track)
    dao.addTrackToPlaylist(PlaylistTrackCrossRef(playlistId = playlistId, trackId = track.id))
  }

  suspend fun updateBookProgress(bookId: String, page: Int, chapter: Int, total: Int) {
    dao.updateBookProgress(bookId, page, chapter, total)
  }

  suspend fun addAnnotation(
    bookId: String,
    chapterIndex: Int,
    pageIndex: Int,
    snippet: String,
    isBookmark: Boolean,
    isHighlight: Boolean,
  ) {
    dao.insertAnnotation(
      BookAnnotationEntity(
        bookId = bookId,
        chapterIndex = chapterIndex,
        pageOrParagraphIndex = pageIndex,
        snippet = snippet,
        isBookmark = isBookmark,
        isHighlight = isHighlight,
      )
    )
  }

  suspend fun deleteAnnotation(id: Long) = dao.deleteAnnotation(id)

  /**
   * Scans audio files selected via zero-permission Android SAF (OpenMultipleDocuments or OpenDocumentTree).
   * Persists extracted metadata in Room so offline music never needs re-scanning.
   */
  suspend fun importAudioUris(uris: List<Uri>, folderLabel: String = "Device Music"): Int =
    withContext(Dispatchers.IO) {
      val imported = mutableListOf<TrackEntity>()
      val retriever = MediaMetadataRetriever()
      try {
        for (uri in uris) {
          runCatching {
            val fileName = queryDisplayName(uri) ?: "Audio Track"
            retriever.setDataSource(context, uri)
            val title =
              retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() } ?: fileName.substringBeforeLast('.')
            val artist =
              retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
            val album =
              retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() } ?: folderLabel
            val durationMs =
              retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            imported.add(
              TrackEntity(
                id = "local_${uri.toString().hashCode()}",
                title = title,
                artist = artist,
                album = album,
                folder = folderLabel,
                durationMs = durationMs,
                mediaUri = uri.toString(),
                artworkUri = null,
                isOnline = false,
                category = "Offline",
                language = "Local",
              )
            )
          }
        }
      } finally {
        runCatching { retriever.release() }
      }
      if (imported.isNotEmpty()) {
        dao.upsertTracks(imported)
      }
      imported.size
    }

  /**
   * Imports a local EPUB, PDF, or TXT book selected via SAF OpenDocument.
   * Uses extension, MIME type, AND magic bytes so extensionless SAF files always open in the right parser.
   */
  suspend fun importLocalBook(uri: Uri): BookEntity? =
    withContext(Dispatchers.IO) {
      val name = queryDisplayName(uri) ?: "Imported Book"
      val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
      val booksDir = File(context.filesDir, "books").apply { mkdirs() }
      val safeBase = name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "book" }
      val tempFile = File(booksDir, "import_${System.currentTimeMillis()}_$safeBase")
      context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(tempFile).use { output -> input.copyTo(output) }
      } ?: return@withContext null

      if (!tempFile.exists() || tempFile.length() == 0L) {
        tempFile.delete()
        return@withContext null
      }

      val sniff = ByteArray(8)
      val read = runCatching { tempFile.inputStream().use { it.read(sniff) } }.getOrDefault(0)
      val isZipMagic = read >= 2 && sniff[0] == 0x50.toByte() && sniff[1] == 0x4B.toByte()
      val isPdfMagic = read >= 4 && String(sniff, 0, 4, Charsets.US_ASCII) == "%PDF"

      val ext = name.substringAfterLast('.', "").uppercase()
      val format =
        when {
          isPdfMagic -> "PDF"
          isZipMagic || ext == "EPUB" || mimeType.contains("epub") -> "EPUB"
          ext == "PDF" || mimeType.contains("pdf") -> "PDF"
          else -> "TXT"
        }

      val destFile = File(booksDir, "local_${System.currentTimeMillis()}.${format.lowercase()}")
      if (!tempFile.renameTo(destFile)) {
        tempFile.copyTo(destFile, overwrite = true)
        tempFile.delete()
      }

      val cleanTitle = name.substringBeforeLast('.').ifBlank { name }
      val entity =
        BookEntity(
          id = "local_book_${destFile.name.hashCode()}",
          title = cleanTitle,
          author = "Local Library",
          language = "Local",
          category = "Imported",
          description = "Imported local $format book ready for offline reading and Story Voice TTS.",
          coverUrl = null,
          downloadUrl = null,
          format = format,
          isAudiobook = false,
          localFilePath = destFile.absolutePath,
          isDownloaded = true,
          sourceLicense = "User Local File",
          lastOpenedAt = System.currentTimeMillis(),
        )
      dao.upsertBook(entity)
      entity
    }

  /**
   * Fetches real legal Creative Commons & Open-Access music streams from Audius and Internet Archive.
   * Only returns items with verified playable stream URLs.
   */
  suspend fun fetchOnlineMusic(category: String, searchQuery: String = ""): List<TrackEntity> =
    withContext(Dispatchers.IO) {
      val combined = mutableListOf<TrackEntity>()

      // 1. Fetch from Audius Open Streaming API (modern tracks + artwork)
      if (category != "Bengali" && category != "Hindi") {
        val audiusResp =
          runCatching {
            if (searchQuery.isNotBlank()) {
              NetworkModule.audiusApi.searchTracks(searchQuery)
            } else {
              val genre =
                when (category) {
                  "Instrumental" -> "Ambient"
                  "Popular" -> "Pop"
                  "New Releases" -> "Electronic"
                  else -> null
                }
              NetworkModule.audiusApi.getTrending(genre = genre)
            }
          }.getOrNull()

        audiusResp?.data.orEmpty().take(12).forEach { at ->
          if (at.id.isNotBlank()) {
            combined.add(
              TrackEntity(
                id = "aud_${at.id}",
                title = at.title.take(80),
                artist = at.user?.name?.take(60) ?: "Audius Artist",
                album = at.genre ?: category,
                folder = "Online • Audius",
                durationMs = at.duration.toLong().coerceAtLeast(30L) * 1000L,
                mediaUri = "https://discoveryprovider.audius.co/v1/tracks/${at.id}/stream?app_name=MMS_Studio",
                artworkUri = at.artwork?.medium ?: at.artwork?.small,
                isOnline = true,
                category = category,
                language = "Multi",
              )
            )
          }
        }
      }

      // 2. Fetch from Internet Archive Open Audio (rich for Bengali, Hindi, and World Music)
      val query =
        buildString {
          append("mediatype:(audio) AND (format:(VBR MP3) OR format:(MP3))")
          if (searchQuery.isNotBlank()) {
            append(" AND (title:($searchQuery) OR creator:($searchQuery) OR subject:($searchQuery))")
          } else {
            when (category) {
              "Bengali" -> append(" AND (subject:(bengali) OR language:(bengali) OR title:(rabindra) OR title:(bangla))")
              "Hindi" -> append(" AND (subject:(hindi) OR language:(hindi) OR subject:(bollywood) OR subject:(hindustani))")
              "English" -> append(" AND (language:(eng) OR language:(english)) AND (subject:(indie) OR subject:(acoustic) OR subject:(jazz) OR subject:(electronic))")
              "Instrumental" -> append(" AND (subject:(instrumental) OR subject:(ambient) OR subject:(piano) OR subject:(classical))")
              "New Releases" -> append(" AND year:[2022 TO 2026]")
              "Popular" -> append(" AND (subject:(electronic) OR subject:(synthwave) OR subject:(lofi))")
              else -> append(" AND (subject:(music) OR subject:(soundtrack) OR subject:(lofi) OR subject:(electronic))")
            }
          }
        }

      val searchResp = runCatching { NetworkModule.archiveApi.search(query = query, rows = 10) }.getOrNull()
      val docs = searchResp?.response?.docs.orEmpty().take(8)

      val archiveResolved =
        coroutineScope {
          docs
            .map { doc ->
              async {
                runCatching {
                  val meta = NetworkModule.archiveApi.getMetadata(doc.identifier)
                  val mp3 =
                    meta.files.firstOrNull { file ->
                      file.name.endsWith(".mp3", ignoreCase = true) &&
                        !file.name.contains("_64kb", ignoreCase = true)
                    } ?: meta.files.firstOrNull { it.name.endsWith(".mp3", ignoreCase = true) }

                  if (mp3 == null) return@async null

                  val encodedName = Uri.encode(mp3.name, "/")
                  val streamUrl = "https://archive.org/download/${doc.identifier}/$encodedName"
                  val coverUrl = "https://archive.org/services/img/${doc.identifier}"
                  val durationSec = mp3.length?.toDoubleOrNull()?.toLong() ?: 180L

                  TrackEntity(
                    id = "ia_${doc.identifier}_${mp3.name.hashCode()}",
                    title = (doc.title ?: mp3.title ?: mp3.name.substringBeforeLast('.')).take(80),
                    artist = doc.creatorText().take(60),
                    album = category,
                    folder = "Online • Archive.org",
                    durationMs = durationSec * 1000L,
                    mediaUri = streamUrl,
                    artworkUri = coverUrl,
                    isOnline = true,
                    category = category,
                    language = doc.languageText(),
                  )
                }.getOrNull()
              }
            }
            .awaitAll()
            .filterNotNull()
        }

      combined.addAll(archiveResolved)
      if (combined.isNotEmpty()) {
        dao.upsertTracks(combined)
      }
      combined
    }

  suspend fun purgeExcludedBooks() =
    withContext(Dispatchers.IO) {
      val snapshot = dao.getAllBooksSnapshot()
      snapshot.filter { BookContentFilter.isExcludedBook(it) }.forEach { book ->
        book.localFilePath?.let { path -> runCatching { File(path).delete() } }
        dao.deleteBookById(book.id)
      }
    }

  /**
   * Fetches real Public Domain & Open Access eBooks from Gutendex (Project Gutenberg) and Internet Archive Texts,
   * backed by curated instant-readable Public Domain Classics (including Mahabharata, Puranas & Pauranik tales).
   */
  suspend fun fetchOnlineBooks(section: String, searchQuery: String = ""): List<BookEntity> =
    withContext(Dispatchers.IO) {
      if (BookContentFilter.isExcludedText(searchQuery)) return@withContext emptyList()
      val results = mutableListOf<BookEntity>()
      val effectiveQuery = StarterClassicsCatalog.normalizeMythologyQuery(searchQuery).trim()

      val langCode =
        when (section) {
          "Bengali Books" -> "bn"
          "Hindi Books" -> "hi"
          "English Books" -> "en"
          else -> null
        }

      val topic =
        when (section) {
          "Mystery" -> "mystery"
          "Romance" -> "romance"
          "Science Fiction" -> "science fiction"
          "Children's Books" -> "children"
          "Educational" -> "history"
          "Novels" -> "fiction"
          "Stories" -> "short stories"
          else -> null
        }

      val gutSearch =
        when {
          effectiveQuery.isNotBlank() -> effectiveQuery
          section == "Mahabharata & Epics" -> "mahabharata"
          section == "Puranas & Pauranik" -> "purana"
          else -> null
        }

      // Run Gutendex and Archive.org in parallel for fast responsiveness
      coroutineScope {
        val gutDeferred = async {
          if (section == "Bengali Books" || section == "Hindi Books") return@async emptyList<BookEntity>()
          val gutResp =
            runCatching {
              NetworkModule.gutendexApi.searchBooks(
                search = gutSearch,
                topic = if (gutSearch == null) topic else null,
                languages = langCode,
              )
            }.getOrNull()

          gutResp?.results.orEmpty().take(16).mapNotNull { book ->
            val authorName = book.authors.firstOrNull()?.name ?: "Classic Author"
            if (BookContentFilter.isExcludedMetadata(book.title, authorName, subjects = book.subjects)) {
              return@mapNotNull null
            }
            val epubUrl = book.formats["application/epub+zip"]
            val txtUrl =
              book.formats["text/plain; charset=utf-8"]
                ?: book.formats.entries.firstOrNull { it.key.startsWith("text/plain") }?.value
            val downloadUrl = epubUrl ?: txtUrl ?: return@mapNotNull null
            val format = if (epubUrl != null) "EPUB" else "TXT"
            val cover = book.formats["image/jpeg"]
            val lang = book.languages.firstOrNull()?.uppercase() ?: "EN"
            BookEntity(
              id = "gut_${book.id}",
              title = book.title.take(100),
              author = authorName,
              language = lang,
              category = section,
              description = book.subjects.take(3).joinToString(" • ").ifEmpty { "Public domain classic edition" },
              coverUrl = cover,
              downloadUrl = downloadUrl,
              format = format,
              isAudiobook = false,
              sourceLicense = "Project Gutenberg (Public Domain)",
            )
          }
        }

        val iaDeferred = async {
          val shouldQueryIa =
            section in setOf("Bengali Books", "Hindi Books", "Mahabharata & Epics", "Puranas & Pauranik") ||
              effectiveQuery.isNotBlank()
          if (!shouldQueryIa) return@async emptyList<BookEntity>()

          val iaQuery =
            buildString {
              append("mediatype:(texts) AND (format:(EPUB) OR format:(Text PDF))")
              append(" AND NOT (title:(quran OR koran OR islam OR islamic OR muslim) OR subject:(quran OR koran OR islam OR islamic OR muslim))")
              if (effectiveQuery.isNotBlank()) {
                append(" AND (title:($effectiveQuery) OR creator:($effectiveQuery) OR subject:($effectiveQuery))")
              } else {
                when (section) {
                  "Mahabharata & Epics" ->
                    append(" AND (title:(mahabharata) OR subject:(mahabharata) OR title:(ramayana) OR subject:(bhagavad gita))")
                  "Puranas & Pauranik" ->
                    append(" AND (subject:(puranas) OR title:(purana) OR title:(pauranik) OR subject:(hindu mythology))")
                  "Bengali Books" -> append(" AND (language:(bengali) OR language:(ben) OR subject:(bengali))")
                  "Hindi Books" -> append(" AND (language:(hindi) OR language:(hin) OR subject:(hindi))")
                  else -> append(" AND (subject:(literature) OR subject:(stories))")
                }
              }
            }
          val iaResp = runCatching { NetworkModule.archiveApi.search(query = iaQuery, rows = 8) }.getOrNull()
          val docs = iaResp?.response?.docs.orEmpty().take(8)
          docs
            .filterNot { doc ->
              BookContentFilter.isExcludedMetadata(doc.title, doc.creatorText(), doc.descriptionText(), category = section)
            }
            .take(6)
            .map { doc ->
              async {
                runCatching {
                  val meta = NetworkModule.archiveApi.getMetadata(doc.identifier)
                  val epub = meta.files.firstOrNull { it.name.endsWith(".epub", ignoreCase = true) }
                  val pdf = meta.files.firstOrNull { it.name.endsWith(".pdf", ignoreCase = true) }
                  val txt = meta.files.firstOrNull { it.name.endsWith("_djvu.txt", ignoreCase = true) || it.name.endsWith(".txt", ignoreCase = true) }
                  val chosen = epub ?: pdf ?: txt ?: return@async null
                  val format =
                    when {
                      epub != null -> "EPUB"
                      pdf != null -> "PDF"
                      else -> "TXT"
                    }
                  val dlUrl = "https://archive.org/download/${doc.identifier}/${Uri.encode(chosen.name, "/")}"
                  BookEntity(
                    id = "iabook_${doc.identifier}",
                    title = (doc.title ?: doc.identifier).take(100),
                    author = doc.creatorText().take(60),
                    language = doc.languageText(),
                    category = section,
                    description = doc.descriptionText().take(180).ifEmpty { "Open Access Archive edition ($format)" },
                    coverUrl = "https://archive.org/services/img/${doc.identifier}",
                    downloadUrl = dlUrl,
                    format = format,
                    isAudiobook = false,
                    sourceLicense = "Internet Archive (Open Access)",
                  )
                }.getOrNull()
              }
            }
            .awaitAll()
            .filterNotNull()
        }

        // Always put curated instant-readable Public Domain classics first so epics/regional books never fail to open
        val starters = StarterClassicsCatalog.starterBooksForSection(section, searchQuery)
        val gutList = gutDeferred.await()
        val iaList = iaDeferred.await()
        results.addAll(starters)
        results.addAll(gutList)
        results.addAll(iaList)
      }

      val deduped =
        results
          .filterNot { BookContentFilter.isExcludedBook(it) }
          .distinctBy { it.id }

      // Preserve existing download state if already in Room (and ensure file still exists on disk)
      val merged =
        deduped.map { remote ->
          val existing = dao.getBookById(remote.id)
          val fileValid = existing?.localFilePath?.let { File(it).exists() && File(it).length() > 0L } == true
          if (existing != null) {
            remote.copy(
              isDownloaded = existing.isDownloaded && fileValid,
              localFilePath = if (fileValid) existing.localFilePath else null,
              lastReadPage = existing.lastReadPage,
              lastReadChapter = existing.lastReadChapter,
              totalPagesOrChapters = existing.totalPagesOrChapters,
              lastOpenedAt = existing.lastOpenedAt,
            )
          } else remote
        }
      if (merged.isNotEmpty()) {
        dao.upsertBooks(merged)
      }
      merged
    }

  suspend fun getCachedBooksFallback(section: String, searchQuery: String): List<BookEntity> =
    withContext(Dispatchers.IO) {
      if (BookContentFilter.isExcludedText(searchQuery)) return@withContext emptyList()
      val cached = dao.getAllBooksSnapshot().filter { !it.isAudiobook }
      val starters = StarterClassicsCatalog.starterBooksForSection(section, searchQuery)
      (cached + starters)
        .filterNot { BookContentFilter.isExcludedBook(it) }
        .distinctBy { it.id }
    }

  /**
   * Fetches real Public Domain Audiobooks from LibriVox + Archive.org spoken word collections.
   */
  suspend fun fetchAudiobooks(genre: String, searchQuery: String = ""): List<BookEntity> =
    withContext(Dispatchers.IO) {
      if (BookContentFilter.isExcludedText(searchQuery)) return@withContext emptyList()
      val effectiveQuery = StarterClassicsCatalog.normalizeMythologyQuery(searchQuery).trim()
      val qGenre =
        when (genre) {
          "Mystery" -> "Mystery"
          "Thriller" -> "Action & Adventure Fiction"
          "Children's Stories" -> "Children's Fiction"
          "Fiction" -> "General Fiction"
          "Puranas & Mythology" -> "Myths, Legends & Fairy Tales"
          else -> null
        }

      val lvTitle =
        when {
          effectiveQuery.isNotBlank() -> effectiveQuery
          genre == "Mahabharata & Epics" -> "Mahabharata"
          genre == "Puranas & Mythology" -> "Purana"
          else -> null
        }

      val combined = mutableListOf<BookEntity>()
      coroutineScope {
        val libriDeferred = async {
          val resp =
            runCatching {
              NetworkModule.libriVoxApi.getAudiobooks(
                genre = if (lvTitle == null) qGenre else null,
                title = lvTitle,
                limit = 14,
              )
            }.getOrNull()

          resp?.books.orEmpty().mapNotNull { lv ->
            val iaId = lv.urlArchive?.substringAfter("/details/")?.trim('/')
            val streamUrl =
              if (!iaId.isNullOrBlank()) {
                val meta = runCatching { NetworkModule.archiveApi.getMetadata(iaId) }.getOrNull()
                val mp3 = meta?.files?.firstOrNull { it.name.endsWith(".mp3", ignoreCase = true) }
                mp3?.let { "https://archive.org/download/$iaId/${Uri.encode(it.name, "/")}" }
              } else null

            if (streamUrl == null) return@mapNotNull null

            BookEntity(
              id = "lv_${lv.id}",
              title = lv.title.take(100),
              author = lv.authors.firstOrNull()?.fullName() ?: "LibriVox",
              language = lv.language,
              category = genre,
              description =
                lv.description
                  .replace(Regex("<[^>]*>"), " ")
                  .replace(Regex("\\s+"), " ")
                  .trim()
                  .take(180),
              coverUrl = iaId?.let { "https://archive.org/services/img/$it" },
              downloadUrl = streamUrl,
              format = "AUDIOBOOK",
              isAudiobook = true,
              audiobookStreamUrlsJson = streamUrl,
              sourceLicense = "LibriVox (Public Domain Audiobook)",
            )
          }
        }

        val archiveAudioDeferred = async {
          val shouldQueryIaAudio =
            genre in setOf("Mahabharata & Epics", "Puranas & Mythology", "Bengali Audiobooks", "Hindi Audiobooks") ||
              effectiveQuery.isNotBlank()
          if (!shouldQueryIaAudio) return@async emptyList<BookEntity>()

          val iaQuery =
            buildString {
              append("mediatype:(audio) AND (format:(VBR MP3) OR format:(MP3))")
              append(" AND NOT (title:(quran OR koran OR islam OR islamic OR muslim) OR subject:(quran OR koran OR islam OR islamic OR muslim))")
              if (effectiveQuery.isNotBlank()) {
                append(" AND (title:($effectiveQuery) OR subject:($effectiveQuery) OR creator:($effectiveQuery))")
              } else {
                when (genre) {
                  "Mahabharata & Epics" ->
                    append(" AND (title:(mahabharata) OR subject:(mahabharata) OR title:(ramayana) OR title:(bhagavad gita))")
                  "Puranas & Mythology" ->
                    append(" AND (title:(purana) OR subject:(puranas) OR title:(pauranik) OR subject:(mythology))")
                  "Bengali Audiobooks" ->
                    append(" AND (language:(bengali) OR language:(ben) OR subject:(bengali)) AND (subject:(story) OR subject:(audiobook) OR subject:(literature))")
                  "Hindi Audiobooks" ->
                    append(" AND (language:(hindi) OR language:(hin) OR subject:(hindi)) AND (subject:(story) OR subject:(audiobook) OR subject:(katha))")
                }
              }
            }
          val resp = runCatching { NetworkModule.archiveApi.search(query = iaQuery, rows = 8) }.getOrNull()
          val docs = resp?.response?.docs.orEmpty().take(8)
          docs
            .filterNot { doc ->
              BookContentFilter.isExcludedMetadata(doc.title, doc.creatorText(), doc.descriptionText(), category = genre)
            }
            .take(6)
            .map { doc ->
              async {
                runCatching {
                  val meta = NetworkModule.archiveApi.getMetadata(doc.identifier)
                  val mp3 = meta.files.firstOrNull { it.name.endsWith(".mp3", ignoreCase = true) } ?: return@async null
                  val streamUrl = "https://archive.org/download/${doc.identifier}/${Uri.encode(mp3.name, "/")}"
                  BookEntity(
                    id = "ia_ab_${doc.identifier}",
                    title = (doc.title ?: doc.identifier).take(100),
                    author = doc.creatorText().take(60),
                    language = doc.languageText(),
                    category = genre,
                    description = doc.descriptionText().take(180).ifEmpty { "Internet Archive Public Domain Audiobook" },
                    coverUrl = "https://archive.org/services/img/${doc.identifier}",
                    downloadUrl = streamUrl,
                    format = "AUDIOBOOK",
                    isAudiobook = true,
                    audiobookStreamUrlsJson = streamUrl,
                    sourceLicense = "Internet Archive (Public Domain Audiobook)",
                  )
                }.getOrNull()
              }
            }
            .awaitAll()
            .filterNotNull()
        }

        combined.addAll(libriDeferred.await())
        combined.addAll(archiveAudioDeferred.await())
      }

      val deduped =
        combined
          .filterNot { BookContentFilter.isExcludedBook(it) }
          .distinctBy { it.id }
      if (deduped.isNotEmpty()) {
        dao.upsertBooks(deduped)
      }
      deduped
    }

  /**
   * Streams & downloads an EPUB, PDF, TXT, or Audiobook MP3 to app-internal storage atomically.
   * Rejects HTML error/rate-limit pages for binary EPUB/PDF targets, auto-falls back to Gutenberg plain text or built-in starter editions when applicable.
   */
  suspend fun downloadBookFile(
    book: BookEntity,
    onProgress: (Float) -> Unit,
  ): Result<BookEntity> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (BookContentFilter.isExcludedBook(book)) {
          error("This book is excluded from the library")
        }
        // Check if file already exists cleanly on disk
        val existingPath = book.localFilePath
        if (existingPath != null && File(existingPath).exists() && File(existingPath).length() > 0L) {
          onProgress(1f)
          return@runCatching book.copy(isDownloaded = true)
        }

        val ext =
          when (book.format.uppercase()) {
            "PDF" -> "pdf"
            "EPUB" -> "epub"
            "AUDIOBOOK" -> "mp3"
            else -> "txt"
          }
        val dir = File(context.filesDir, if (book.isAudiobook) "audiobooks" else "books").apply { mkdirs() }
        val target = File(dir, "${book.id}.$ext")

        // If this is a curated starter book and offline/local-first is instant or downloadUrl is null
        val url = book.downloadUrl
        if (url == null && StarterClassicsCatalog.hasBuiltInEdition(book.id)) {
          StarterClassicsCatalog.materializeStarterContent(book.id, target)
          onProgress(1f)
          dao.upsertBook(book.copy(isDownloaded = true, localFilePath = target.absolutePath))
          return@runCatching book.copy(isDownloaded = true, localFilePath = target.absolutePath)
        }

        val primaryUrl = url ?: error("No downloadable URL available")
        val downloadAttempt = tryDownloadValidated(primaryUrl, book.format, target, onProgress)

        if (downloadAttempt.isSuccess) {
          onProgress(1f)
          val updated = book.copy(isDownloaded = true, localFilePath = target.absolutePath)
          dao.upsertBook(updated)
          return@runCatching updated
        }

        // Fallback 1: If Project Gutenberg EPUB returned HTML or failed, try plain-text UTF-8 mirror
        if (book.id.startsWith("gut_")) {
          val gutId = book.id.removePrefix("gut_")
          val fallbackTxtTarget = File(dir, "${book.id}.txt")
          val txtUrl = "https://www.gutenberg.org/cache/epub/$gutId/pg$gutId.txt"
          val txtAttempt = tryDownloadValidated(txtUrl, "TXT", fallbackTxtTarget, onProgress)
          if (txtAttempt.isSuccess) {
            onProgress(1f)
            val updated = book.copy(format = "TXT", isDownloaded = true, localFilePath = fallbackTxtTarget.absolutePath)
            dao.upsertBook(updated)
            return@runCatching updated
          }
        }

        // Fallback 2: If starter classic network download failed, materialize built-in offline classic
        if (StarterClassicsCatalog.hasBuiltInEdition(book.id)) {
          val txtTarget = File(dir, "${book.id}.txt")
          StarterClassicsCatalog.materializeStarterContent(book.id, txtTarget)
          onProgress(1f)
          val updated = book.copy(format = "TXT", isDownloaded = true, localFilePath = txtTarget.absolutePath)
          dao.upsertBook(updated)
          return@runCatching updated
        }

        throw (downloadAttempt.exceptionOrNull() ?: IllegalStateException("Download failed"))
      }
    }

  private fun tryDownloadValidated(
    url: String,
    expectedFormat: String,
    target: File,
    onProgress: (Float) -> Unit,
  ): Result<File> =
    runCatching {
      val tmpFile = File(target.parentFile, "${target.name}.tmp")
      tmpFile.delete()
      val req = Request.Builder().url(url).build()
      NetworkModule.okHttpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
        val contentType = resp.header("Content-Type").orEmpty().lowercase()
        val body = resp.body ?: error("Empty response body")
        val contentLength = body.contentLength()

        if ((expectedFormat.equals("EPUB", true) || expectedFormat.equals("PDF", true)) && contentType.contains("text/html")) {
          error("Server returned an HTML page instead of $expectedFormat")
        }

        body.byteStream().use { input ->
          FileOutputStream(tmpFile).use { output ->
            val buf = ByteArray(8192)
            var bytesRead = 0L
            var read: Int
            while (input.read(buf).also { read = it } != -1) {
              output.write(buf, 0, read)
              bytesRead += read
              if (contentLength > 0) {
                onProgress((bytesRead.toFloat() / contentLength.toFloat()).coerceIn(0.05f, 0.98f))
              } else {
                onProgress(0.55f)
              }
            }
          }
        }
      }

      if (!tmpFile.exists() || tmpFile.length() == 0L) {
        tmpFile.delete()
        error("Downloaded file was empty")
      }

      // Validate magic bytes so an HTML 404/rate-limit page never gets saved as EPUB or PDF
      val header = ByteArray(32)
      val n = tmpFile.inputStream().use { it.read(header) }
      val headStr = if (n > 0) String(header, 0, n, Charsets.UTF_8).trimStart().lowercase() else ""
      if (expectedFormat.equals("EPUB", true) && !(n >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte())) {
        if (headStr.startsWith("<!doctype") || headStr.startsWith("<html")) {
          tmpFile.delete()
          error("Remote server returned web page instead of EPUB archive")
        }
      }
      if (expectedFormat.equals("PDF", true) && !(n >= 4 && String(header, 0, 4, Charsets.US_ASCII) == "%PDF")) {
        tmpFile.delete()
        error("Remote server did not return a valid PDF document")
      }

      target.delete()
      if (!tmpFile.renameTo(target)) {
        tmpFile.copyTo(target, overwrite = true)
        tmpFile.delete()
      }
      target
    }

  suspend fun deleteDownloadedBook(book: BookEntity) =
    withContext(Dispatchers.IO) {
      book.localFilePath?.let { path -> runCatching { File(path).delete() } }
      dao.updateBookDownload(book.id, false, null)
    }

  fun calculateDownloadedStorageMb(): Double {
    val booksSize = File(context.filesDir, "books").walkTopDown().filter { it.isFile }.sumOf { it.length() }
    val audioSize = File(context.filesDir, "audiobooks").walkTopDown().filter { it.isFile }.sumOf { it.length() }
    val ttsCacheSize = File(context.filesDir, "tts_cache").walkTopDown().filter { it.isFile }.sumOf { it.length() }
    return (booksSize + audioSize + ttsCacheSize) / (1024.0 * 1024.0)
  }

  private fun queryDisplayName(uri: Uri): String? {
    return runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
      }
    }.getOrNull()
  }
}
