package com.example.data.remote

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.BookAnnotationEntity
import com.example.data.local.BookEntity
import com.example.data.local.CachedSearchQueryEntity
import com.example.data.local.MIN_SONG_DURATION_MS
import com.example.data.local.MmsDao
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackCrossRef
import com.example.data.local.SearchCacheTrackCrossRef
import com.example.data.local.TrackEntity
import com.example.data.local.VideoEntity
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

data class CachedMusicFetchResult(
  val tracks: List<TrackEntity>,
  val isFromCache: Boolean,
  val cachedAtMs: Long? = null,
)

class MmsRepository(
  private val context: Context,
  private val dao: MmsDao,
) {
  val offlineTracks: Flow<List<TrackEntity>> =
    dao.observeOfflineTracks().map { list -> list.filter { it.durationMs >= MIN_SONG_DURATION_MS } }
  val onlineTracks: Flow<List<TrackEntity>> =
    dao.observeOnlineTracks().map { list ->
      list.filter {
        (it.id.startsWith("orig_") || it.id.startsWith("json_")) &&
          (it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS)
      }
    }
  val favoriteTracks: Flow<List<TrackEntity>> =
    dao.observeFavoriteTracks().map { list ->
      list.filter {
        (!it.isOnline || it.id.startsWith("orig_") || it.id.startsWith("json_")) &&
          (it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS)
      }
    }
  val recentlyPlayedTracks: Flow<List<TrackEntity>> =
    dao.observeRecentlyPlayedTracks().map { list ->
      list.filter {
        (!it.isOnline || it.id.startsWith("orig_") || it.id.startsWith("json_")) &&
          (it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS)
      }
    }
  val playlists: Flow<List<PlaylistEntity>> = dao.observePlaylists()
  val cachedOnlineSongs: Flow<List<TrackEntity>> =
    dao.observeAllCachedOriginalTracks().map { list ->
      list.filter { it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS }
    }
  val recentSearchQueries: Flow<List<CachedSearchQueryEntity>> = dao.observeRecentSearchQueries()
  val offlineVideos: Flow<List<VideoEntity>> = dao.observeOfflineVideos()
  val onlineVideos: Flow<List<VideoEntity>> = dao.observeOnlineVideos()
  val allBooks: Flow<List<BookEntity>> =
    dao.observeAllBooks().map { list -> list.filterNot { BookContentFilter.isExcludedBook(it) } }
  val downloadedBooks: Flow<List<BookEntity>> =
    dao.observeDownloadedBooks().map { list -> list.filterNot { BookContentFilter.isExcludedBook(it) } }
  val recentlyReadBooks: Flow<List<BookEntity>> =
    dao.observeRecentlyReadBooks().map { list -> list.filterNot { BookContentFilter.isExcludedBook(it) } }

  fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>> = dao.observePlaylistTracks(playlistId)
  fun observeCachedSearchResults(
    category: String,
    searchQuery: String = "",
    languageFilter: String = "All",
  ): Flow<List<TrackEntity>> = dao.observeCachedSearchTracks(buildMusicCacheKey(category, searchQuery, languageFilter))

  fun observeAnnotations(bookId: String): Flow<List<BookAnnotationEntity>> = dao.observeAnnotations(bookId)

  suspend fun cacheResolvedStreamUrl(trackId: String, streamUrl: String) {
    withContext(Dispatchers.IO) {
      if (streamUrl.startsWith("http")) {
        dao.updateTrackResolvedStream(trackId, streamUrl)
      }
    }
  }

  suspend fun purgeShortTracks() =
    withContext(Dispatchers.IO) {
      dao.deleteShortTracks(MIN_SONG_DURATION_MS)
      dao.purgeNonOriginalOnlineTracks()
    }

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

            // Strictly enforce no songs allowed under 1 minute (60,000 ms)
            if (durationMs < MIN_SONG_DURATION_MS) {
              return@runCatching
            }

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
      dao.deleteShortTracks(MIN_SONG_DURATION_MS)
      if (imported.isNotEmpty()) {
        dao.upsertTracks(imported)
      }
      imported.size
    }

  suspend fun importVideoUris(uris: List<Uri>, folderLabel: String = "Device Videos"): Int =
    withContext(Dispatchers.IO) {
      val imported = mutableListOf<VideoEntity>()
      val retriever = MediaMetadataRetriever()
      try {
        for (uri in uris) {
          runCatching {
            val fileName = queryDisplayName(uri) ?: "Video"
            retriever.setDataSource(context, uri)
            val title =
              retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() } ?: fileName.substringBeforeLast('.')
            val durationMs =
              retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width =
              retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height =
              retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val resLabel =
              when {
                height >= 2160 || width >= 3840 -> "4K UHD"
                height >= 1080 || width >= 1920 -> "1080p FHD"
                height >= 720 || width >= 1280 -> "720p HD"
                height > 0 -> "${height}p"
                else -> "HD"
              }
            imported.add(
              VideoEntity(
                id = "local_vid_${uri.toString().hashCode()}",
                title = title.take(100),
                mediaUri = uri.toString(),
                artworkUri = uri.toString(),
                durationMs = durationMs,
                folder = folderLabel,
                isOnline = false,
                category = "Offline",
                resolutionLabel = resLabel,
              )
            )
          }
        }
      } finally {
        runCatching { retriever.release() }
      }
      if (imported.isNotEmpty()) {
        dao.upsertVideos(imported)
      }
      imported.size
    }

  suspend fun fetchOnlineMovies(searchQuery: String = ""): List<VideoEntity> =
    withContext(Dispatchers.IO) {
      val q =
        buildString {
          append("mediatype:(movies) AND format:(MPEG4)")
          if (searchQuery.isNotBlank()) {
            append(" AND (title:($searchQuery) OR subject:($searchQuery) OR creator:($searchQuery))")
          } else {
            append(" AND (collection:(feature_films) OR subject:(sci-fi) OR subject:(adventure) OR subject:(comedy))")
          }
        }
      val searchResp = runCatching { NetworkModule.archiveApi.search(query = q, rows = 12) }.getOrNull()
      val docs = searchResp?.response?.docs.orEmpty().take(10)
      val videos =
        coroutineScope {
          docs
            .map { doc ->
              async {
                runCatching {
                  val meta = NetworkModule.archiveApi.getMetadata(doc.identifier)
                  val mp4 =
                    meta.files.firstOrNull {
                      it.name.endsWith(".mp4", ignoreCase = true) && !it.name.contains("_512kb", true)
                    } ?: meta.files.firstOrNull { it.name.endsWith(".mp4", ignoreCase = true) }
                      ?: return@async null
                  val durSec = mp4.length?.toDoubleOrNull()?.toLong() ?: 0L
                  VideoEntity(
                    id = "ia_vid_${doc.identifier}",
                    title = (doc.title ?: doc.identifier).take(100),
                    mediaUri = "https://archive.org/download/${doc.identifier}/${Uri.encode(mp4.name, "/")}",
                    artworkUri = "https://archive.org/services/img/${doc.identifier}",
                    durationMs = durSec * 1000L,
                    folder = "Online • Archive Films",
                    isOnline = true,
                    category = doc.languageText(),
                    resolutionLabel = "Stream MP4",
                  )
                }.getOrNull()
              }
            }
            .awaitAll()
            .filterNotNull()
        }
      if (videos.isNotEmpty()) {
        dao.upsertVideos(videos)
      }
      videos
    }

  suspend fun addCustomOnlineVideo(title: String, streamUrl: String): VideoEntity {
    val cleanTitle = title.trim().ifEmpty { streamUrl.substringAfterLast('/').substringBefore('?').ifEmpty { "Online Stream" } }
    val entity =
      VideoEntity(
        id = "url_vid_${streamUrl.hashCode()}",
        title = cleanTitle.take(100),
        mediaUri = streamUrl.trim(),
        artworkUri = null,
        durationMs = 0L,
        folder = "Direct Stream",
        isOnline = true,
        category = "Custom URL",
        resolutionLabel = "Direct Stream",
      )
    dao.upsertVideo(entity)
    return entity
  }

  suspend fun saveVideoProgress(videoId: String, positionMs: Long) {
    dao.updateVideoProgress(videoId, positionMs.coerceAtLeast(0L))
  }

  suspend fun saveVideoSubtitle(videoId: String, subtitleUri: String?) {
    dao.updateVideoSubtitle(videoId, subtitleUri)
  }

  suspend fun deleteVideo(videoId: String) {
    dao.deleteVideoById(videoId)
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

  fun buildMusicCacheKey(
    category: String,
    searchQuery: String = "",
    languageFilter: String = "All",
  ): String {
    val effectiveLang =
      when {
        !languageFilter.equals("All", ignoreCase = true) -> languageFilter
        category in setOf("Bengali", "Hindi", "English", "Instrumental") -> category
        else -> "All"
      }
    return "${category.trim().lowercase()}|${effectiveLang.trim().lowercase()}|${searchQuery.trim().lowercase()}"
  }

  suspend fun getCachedMusicInstant(
    category: String,
    searchQuery: String = "",
    languageFilter: String = "All",
  ): List<TrackEntity> =
    withContext(Dispatchers.IO) {
      readBestOfflineMusicCache(category, searchQuery, languageFilter)
    }

  /**
   * Cache-first / Offline-resilient Spotify-grade music fetcher:
   * - Fetches verified studio tracks & resolves top audio streams when online, caching full
   *   TrackEntity metadata + exact ranked search query results inside Room.
   * - When internet is unavailable or returns empty, seamlessly serves cached Room tracks
   *   and offline search matches without requiring network connectivity.
   */
  suspend fun fetchOnlineMusicWithCache(
    category: String,
    searchQuery: String = "",
    languageFilter: String = "All",
  ): CachedMusicFetchResult =
    withContext(Dispatchers.IO) {
      dao.deleteShortTracks(MIN_SONG_DURATION_MS)
      dao.purgeNonOriginalOnlineTracks()

      val effectiveLang =
        when {
          !languageFilter.equals("All", ignoreCase = true) -> languageFilter
          category in setOf("Bengali", "Hindi", "English", "Instrumental") -> category
          else -> "All"
        }
      val cacheKey = buildMusicCacheKey(category, searchQuery, effectiveLang)

      // 1. Primary Spotify-grade Official Studio Catalog (Deezer Charts/Search + iTunes Official Music)
      val catalogTracks =
        runCatching {
          OriginalMusicCatalog.fetchVerifiedOriginalCatalog(
            category = category,
            searchQuery = searchQuery,
            languageFilter = effectiveLang,
          )
        }.getOrDefault(emptyList())

      // 2. Supplement or serve Official YouTube Music Songs (Topic / VEVO / Artist Official Audio)
      val combined =
        runCatching {
          if (category == "YouTube Music" && catalogTracks.isEmpty()) {
            val ytQuery = searchQuery.ifBlank { "top hits" }
            YouTubeMusicRepository.searchAndResolveTracks(ytQuery, effectiveLang, maxItems = 18)
          } else if (searchQuery.isNotBlank() && catalogTracks.size < 8) {
            val ytSupplement = YouTubeMusicRepository.searchAndResolveTracks(searchQuery, effectiveLang, maxItems = 10)
            (catalogTracks + ytSupplement).distinctBy { OriginalMusicCatalog.dedupeNormalizedKey(it.title, it.artist) }
          } else {
            catalogTracks
          }
        }.getOrDefault(catalogTracks)

      // 3. Eagerly pre-resolve the first 3 verified tracks so tapping play starts right away
      val preResolved =
        if (combined.isNotEmpty()) {
          runCatching { YouTubeMusicRepository.preResolveTopTracks(combined, count = 3) }.getOrDefault(combined)
        } else {
          emptyList()
        }

      val now = System.currentTimeMillis()
      val filtered =
        preResolved
          .filter {
            (it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS) &&
              OriginalMusicCatalog.isAuthenticOriginalSong(it.title, it.artist, it.album, it.durationMs)
          }
          .distinctBy { it.id }

      if (filtered.isNotEmpty()) {
        val mergedForRoom =
          filtered.map { remote ->
            val existing = dao.getTrackById(remote.id)
            val resolvedUrl =
              if (remote.mediaUri.startsWith("http")) remote.mediaUri else existing?.resolvedStreamUrl
            val resolvedAt =
              if (remote.mediaUri.startsWith("http")) now else (existing?.resolvedStreamAt ?: 0L)
            if (existing != null) {
              remote.copy(
                isFavorite = existing.isFavorite,
                lastPlayedAt = existing.lastPlayedAt,
                playCount = existing.playCount,
                lyrics = existing.lyrics ?: remote.lyrics,
                cachedAt = now,
                resolvedStreamUrl = resolvedUrl,
                resolvedStreamAt = resolvedAt,
              )
            } else {
              remote.copy(
                cachedAt = now,
                resolvedStreamUrl = resolvedUrl,
                resolvedStreamAt = resolvedAt,
              )
            }
          }

        dao.upsertTracks(mergedForRoom)
        dao.upsertCachedSearchQuery(
          CachedSearchQueryEntity(
            cacheKey = cacheKey,
            category = category,
            language = effectiveLang,
            queryText = searchQuery.trim(),
            resultCount = mergedForRoom.size,
            cachedAt = now,
          )
        )
        dao.deleteSearchCacheRefs(cacheKey)
        dao.insertSearchCacheCrossRefs(
          mergedForRoom.mapIndexed { idx, track ->
            SearchCacheTrackCrossRef(
              cacheKey = cacheKey,
              trackId = track.id,
              rankOrder = idx,
              cachedAt = now,
            )
          }
        )
        return@withContext CachedMusicFetchResult(
          tracks = mergedForRoom,
          isFromCache = false,
          cachedAtMs = now,
        )
      }

      // Offline / Network Fallback: retrieve matching search or catalog tracks directly from Room
      val offlineFallback = readBestOfflineMusicCache(category, searchQuery, effectiveLang)
      val meta = dao.getCachedSearchMeta(cacheKey)
      CachedMusicFetchResult(
        tracks = offlineFallback,
        isFromCache = offlineFallback.isNotEmpty(),
        cachedAtMs = meta?.cachedAt ?: offlineFallback.maxOfOrNull { it.cachedAt },
      )
    }

  private suspend fun readBestOfflineMusicCache(
    category: String,
    searchQuery: String,
    languageFilter: String,
  ): List<TrackEntity> {
    val effectiveLang =
      when {
        !languageFilter.equals("All", ignoreCase = true) -> languageFilter
        category in setOf("Bengali", "Hindi", "English", "Instrumental") -> category
        else -> "All"
      }
    val exactKey = buildMusicCacheKey(category, searchQuery, effectiveLang)
    val exactMatches = dao.getCachedSearchTracksSnapshot(exactKey)
    if (exactMatches.isNotEmpty()) {
      return exactMatches.filter { it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS }
    }

    val cleanQuery = searchQuery.trim()
    if (cleanQuery.isNotBlank()) {
      val textMatches = dao.searchCachedSongsByText("%$cleanQuery%")
      if (textMatches.isNotEmpty()) {
        return textMatches.filter { it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS }
      }
      return emptyList()
    }

    val catLangMatches = dao.getCachedSongsByCategoryOrLanguage(category, effectiveLang)
    if (catLangMatches.isNotEmpty()) {
      return catLangMatches.filter { it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS }
    }

    return dao.getCachedOriginalTracksSnapshot(limit = 40)
      .filter { it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS }
  }

  suspend fun fetchOnlineMusic(
    category: String,
    searchQuery: String = "",
    languageFilter: String = "All",
  ): List<TrackEntity> = fetchOnlineMusicWithCache(category, searchQuery, languageFilter).tracks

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
