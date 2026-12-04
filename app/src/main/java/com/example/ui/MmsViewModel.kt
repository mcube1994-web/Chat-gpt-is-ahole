package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AiAudioRoutingMonitor
import com.example.audio.AiMusicCurator
import com.example.audio.EqualizerState
import com.example.audio.FftSnapshot
import com.example.audio.ShuffleMode
import com.example.audio.SpatialSoundMode
import com.example.data.local.BookAnnotationEntity
import com.example.data.local.BookEntity
import com.example.data.local.CachedSearchQueryEntity
import com.example.data.local.MmsDatabase
import com.example.data.local.MmsPreferences
import com.example.data.local.MmsSettings
import com.example.data.local.PlaylistEntity
import com.example.data.local.TrackEntity
import com.example.data.local.VideoEntity
import com.example.data.local.VisualizerPreset
import com.example.data.remote.MmsRepository
import com.example.juno.JunoCoordinator
import com.example.juno.JunoExecutionOutcome
import com.example.juno.JunoIntent
import com.example.juno.JunoParsedResult
import com.example.juno.JunoWakeService
import com.example.media.PlaybackUiState
import com.example.media.PlayerManager
import com.example.media.SharedAudioEngine
import com.example.tts.StoryVoiceEngine
import com.example.tts.StoryVoiceState
import com.example.ui.components.MmsRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class UnifiedOnlineSearchState(
  val query: String = "",
  val isSearching: Boolean = false,
  val music: List<TrackEntity> = emptyList(),
  val movies: List<VideoEntity> = emptyList(),
  val books: List<BookEntity> = emptyList(),
  val audiobooks: List<BookEntity> = emptyList(),
) {
  val totalCount: Int
    get() = music.size + movies.size + books.size + audiobooks.size
}

class MmsViewModel(application: Application) : AndroidViewModel(application) {
  private val db = MmsDatabase.getInstance(application)
  val prefs = MmsPreferences(application)
  val repository = MmsRepository(application, db.mmsDao())

  private val _settingsLoaded = MutableStateFlow(false)
  val settingsLoaded: StateFlow<Boolean> = _settingsLoaded.asStateFlow()

  val settings: StateFlow<MmsSettings> =
    prefs.settingsFlow.stateIn(viewModelScope, SharingStarted.Eagerly, MmsSettings())

  val offlineTracks: StateFlow<List<TrackEntity>> =
    repository.offlineTracks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val onlineTracksCached: StateFlow<List<TrackEntity>> =
    repository.onlineTracks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val cachedOnlineSongs: StateFlow<List<TrackEntity>> =
    repository.cachedOnlineSongs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val recentMusicSearches: StateFlow<List<CachedSearchQueryEntity>> =
    repository.recentSearchQueries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val favoriteTracks: StateFlow<List<TrackEntity>> =
    repository.favoriteTracks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val recentlyPlayedTracks: StateFlow<List<TrackEntity>> =
    repository.recentlyPlayedTracks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val playlists: StateFlow<List<PlaylistEntity>> =
    repository.playlists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val offlineVideos: StateFlow<List<VideoEntity>> =
    repository.offlineVideos.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val onlineVideos: StateFlow<List<VideoEntity>> =
    repository.onlineVideos.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val allBooks: StateFlow<List<BookEntity>> =
    repository.allBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val downloadedBooks: StateFlow<List<BookEntity>> =
    repository.downloadedBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val recentlyReadBooks: StateFlow<List<BookEntity>> =
    repository.recentlyReadBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val equalizerState: StateFlow<EqualizerState> = SharedAudioEngine.equalizerController.state
  val storyVoiceState: StateFlow<StoryVoiceState> = StoryVoiceEngine.state

  val playerManager =
    PlayerManager(application, viewModelScope) { track ->
      viewModelScope.launch {
        repository.markTrackPlayed(track)
        if (track.isOnline && track.mediaUri.startsWith("http")) {
          repository.cacheResolvedStreamUrl(track.id, track.mediaUri)
        }
        prefs.update { it.copy(lastTrackId = track.id) }
      }
    }

  val playbackState: StateFlow<PlaybackUiState> = playerManager.uiState
  val fftFlow: StateFlow<FftSnapshot> = playerManager.fftFlow

  private val _onlineMusicCategory = MutableStateFlow("Trending")
  val onlineMusicCategory: StateFlow<String> = _onlineMusicCategory.asStateFlow()

  private val _onlineMusicLanguage = MutableStateFlow("All")
  val onlineMusicLanguage: StateFlow<String> = _onlineMusicLanguage.asStateFlow()

  private val _onlineMusicSearchQuery = MutableStateFlow("")
  val onlineMusicSearchQuery: StateFlow<String> = _onlineMusicSearchQuery.asStateFlow()

  private val _onlineMusicResults = MutableStateFlow<List<TrackEntity>>(emptyList())
  val onlineMusicResults: StateFlow<List<TrackEntity>> = _onlineMusicResults.asStateFlow()

  private val _isOnlineMusicFromCache = MutableStateFlow(false)
  val isOnlineMusicFromCache: StateFlow<Boolean> = _isOnlineMusicFromCache.asStateFlow()

  private val _isLoadingOnlineMusic = MutableStateFlow(false)
  val isLoadingOnlineMusic: StateFlow<Boolean> = _isLoadingOnlineMusic.asStateFlow()

  private val _isLoadingOnlineVideos = MutableStateFlow(false)
  val isLoadingOnlineVideos: StateFlow<Boolean> = _isLoadingOnlineVideos.asStateFlow()

  private val _onlineMusicError = MutableStateFlow<String?>(null)
  val onlineMusicError: StateFlow<String?> = _onlineMusicError.asStateFlow()

  private val _bookSection = MutableStateFlow("Trending Books")
  val bookSection: StateFlow<String> = _bookSection.asStateFlow()

  private val _onlineBooksResults = MutableStateFlow<List<BookEntity>>(emptyList())
  val onlineBooksResults: StateFlow<List<BookEntity>> = _onlineBooksResults.asStateFlow()

  private val _audiobookResults = MutableStateFlow<List<BookEntity>>(emptyList())
  val audiobookResults: StateFlow<List<BookEntity>> = _audiobookResults.asStateFlow()

  private val _isLoadingBooks = MutableStateFlow(false)
  val isLoadingBooks: StateFlow<Boolean> = _isLoadingBooks.asStateFlow()

  private val _booksError = MutableStateFlow<String?>(null)
  val booksError: StateFlow<String?> = _booksError.asStateFlow()

  private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
  val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress.asStateFlow()

  private val _statusBanner = MutableStateFlow<String?>(null)
  val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

  private val _activeReaderBook = MutableStateFlow<BookEntity?>(null)
  val activeReaderBook: StateFlow<BookEntity?> = _activeReaderBook.asStateFlow()

  private val _handsFreeTouchLocked = MutableStateFlow(false)
  val handsFreeTouchLocked: StateFlow<Boolean> = _handsFreeTouchLocked.asStateFlow()

  private val _handsFreeAutoAnnounce = MutableStateFlow(false)
  val handsFreeAutoAnnounce: StateFlow<Boolean> = _handsFreeAutoAnnounce.asStateFlow()

  private val _locationLocalHour = MutableStateFlow<Int?>(null)
  val locationLocalHour: StateFlow<Int?> = _locationLocalHour.asStateFlow()

  private val _locationIsDay = MutableStateFlow<Boolean?>(null)
  val locationIsDay: StateFlow<Boolean?> = _locationIsDay.asStateFlow()

  private val _aiSuggestedTracks = MutableStateFlow<List<TrackEntity>>(emptyList())
  val aiSuggestedTracks: StateFlow<List<TrackEntity>> = _aiSuggestedTracks.asStateFlow()

  private val _unifiedOnlineSearch = MutableStateFlow(UnifiedOnlineSearchState())
  val unifiedOnlineSearch: StateFlow<UnifiedOnlineSearchState> = _unifiedOnlineSearch.asStateFlow()

  private var unifiedSearchJob: Job? = null

  init {
    playerManager.connect()
    StoryVoiceEngine.init(application)
    AiAudioRoutingMonitor.startMonitoring(application)
    // Continuously feed known tracks to PlayerManager for zero-wait pre-buffering & AI Shuffle picks
    viewModelScope.launch {
      val mergedPoolFlow =
        combine(
          offlineTracks,
          onlineTracksCached,
          _onlineMusicResults,
          favoriteTracks,
          recentlyPlayedTracks,
        ) { offline, cached, online, favs, recent ->
          (favs + recent + offline + online + cached).distinctBy { it.id }
        }
      combine(
        mergedPoolFlow,
        playbackState.map { it.currentTrack }.distinctUntilChanged(),
      ) { merged, currentTrack ->
        merged to currentTrack
      }.collect { (merged, currentTrack) ->
        playerManager.updateDiscoveryPool(merged)
        _aiSuggestedTracks.value = AiMusicCurator.suggestLovedTracks(merged, currentTrack, limit = 16)
      }
    }
    var eqRestored = false
    // Apply saved 10-band AI EQ, Routing & Visualizer preferences
    viewModelScope.launch {
      prefs.settingsFlow.collect { s ->
        SharedAudioEngine.equalizerController.setEnabled(s.eqEnabled)
        if (!eqRestored) {
          eqRestored = true
          SharedAudioEngine.equalizerController.applyPreset(s.eqPresetName, s.eqCustomBandsCsv)
        }
        SharedAudioEngine.equalizerController.setBassStrength(s.eqBassStrength)
        SharedAudioEngine.equalizerController.setTrebleBoost(s.eqTrebleBoost)
        SharedAudioEngine.equalizerController.setBalance(s.eqBalance)
        SharedAudioEngine.equalizerController.setPreampDb(s.eqPreampDb)
        SharedAudioEngine.equalizerController.setAiEnhance(s.aiEnhanceEnabled, s.aiEnhanceStrength)
        SharedAudioEngine.equalizerController.setAudioReactiveEq(s.audioReactiveEqEnabled)
        SharedAudioEngine.notificationVisualizerEnabled = s.notificationVisualizerEnabled
        AiAudioRoutingMonitor.setOverrideByName(s.audioRoutingOverride, application)
        _onlineMusicLanguage.value = s.onlineMusicLanguage
        StoryVoiceEngine.setSpeechRate(s.ttsSpeechRate)
        StoryVoiceEngine.setPitch(s.ttsPitch)
        if (s.ttsPreferredVoiceName.isNotBlank()) {
          StoryVoiceEngine.selectVoice(s.ttsPreferredVoiceName)
        }
        _settingsLoaded.value = true
      }
    }
    // Purge any cached short tracks (< 1 min) and excluded books before loading catalogs
    viewModelScope.launch {
      repository.purgeShortTracks()
      repository.purgeExcludedBooks()
      loadBooksCatalog("Trending Books")
      loadAudiobooks("Fiction")
      loadOnlineMovies()
    }
    loadOnlineMusic("Trending")
  }

  fun clearBanner() {
    _statusBanner.value = null
  }

  fun showMessage(msg: String) {
    _statusBanner.value = msg
  }

  fun updateSettings(block: (MmsSettings) -> MmsSettings) {
    viewModelScope.launch { prefs.update(block) }
  }

  fun setHandsFreeTouchLocked(locked: Boolean) {
    _handsFreeTouchLocked.value = locked
  }

  fun setHandsFreeAutoAnnounce(enabled: Boolean) {
    _handsFreeAutoAnnounce.value = enabled
  }

  fun syncLiveLocationWeather(userInitiated: Boolean = false) {
    viewModelScope.launch {
      val app = getApplication<Application>()
      com.example.data.remote.LocationWeatherRepository.fetchLiveLocationWeather(app)
        .onSuccess { live ->
          _locationLocalHour.value = live.localHour
          _locationIsDay.value = live.isDay
          prefs.update {
            it.copy(
              autoScenicByTimeWeather = true,
              liveLocationWeatherEnabled = true,
              weatherCondition = live.weatherCondition,
              locationCityLabel = live.cityLabel,
            )
          }
          if (userInitiated) {
            _statusBanner.value = "Synced weather: ${live.weatherCondition} (${live.cityLabel})"
          }
        }
        .onFailure { err ->
          if (userInitiated) {
            _statusBanner.value = err.localizedMessage ?: "Could not fetch location weather"
          }
        }
    }
  }

  fun loadOnlineMusic(
    category: String,
    search: String = "",
    language: String = _onlineMusicLanguage.value,
  ) {
    _onlineMusicCategory.value = category
    _onlineMusicLanguage.value = language
    _onlineMusicSearchQuery.value = search
    viewModelScope.launch {
      prefs.update { it.copy(onlineMusicLanguage = language) }
      _isLoadingOnlineMusic.value = true
      _onlineMusicError.value = null

      // Step 1: Display Room-cached song metadata / search results immediately (works offline!)
      val instantCache = runCatching { repository.getCachedMusicInstant(category, search, language) }.getOrDefault(emptyList())
      if (instantCache.isNotEmpty()) {
        _onlineMusicResults.value = instantCache
        _isOnlineMusicFromCache.value = true
      }

      // Step 2: Refresh from live Spotify-grade catalog and update Room cache, or retain offline cache
      runCatching { repository.fetchOnlineMusicWithCache(category, search, language) }
        .onSuccess { res ->
          _onlineMusicResults.value = res.tracks
          _isOnlineMusicFromCache.value = res.isFromCache
          if (res.tracks.isEmpty()) {
            _onlineMusicError.value =
              "No cached or online songs matched '$category' ($language). Connect to internet once to cache more."
          } else {
            _onlineMusicError.value = null
          }
        }
        .onFailure { err ->
          if (instantCache.isNotEmpty()) {
            _onlineMusicResults.value = instantCache
            _isOnlineMusicFromCache.value = true
            _onlineMusicError.value = null
          } else {
            _isOnlineMusicFromCache.value = false
            _onlineMusicError.value = err.localizedMessage ?: "Offline and no cached songs matched yet."
          }
        }
      _isLoadingOnlineMusic.value = false
    }
  }

  fun searchAllOnline(rawQuery: String) {
    val q = rawQuery.trim()
    if (q.isBlank()) {
      clearUnifiedSearch()
      return
    }
    unifiedSearchJob?.cancel()
    unifiedSearchJob =
      viewModelScope.launch {
        val instantMusicCache = runCatching { repository.getCachedMusicInstant("YouTube Music", q, _onlineMusicLanguage.value) }.getOrDefault(emptyList())
        val offlineInit =
          offlineTracks.value.filter {
            it.title.contains(q, ignoreCase = true) ||
              it.artist.contains(q, ignoreCase = true) ||
              it.album.contains(q, ignoreCase = true)
          }
        val initialCachedMusic = (offlineInit + instantMusicCache).distinctBy { it.id }
        _unifiedOnlineSearch.value =
          _unifiedOnlineSearch.value.copy(
            query = q,
            isSearching = true,
            music = initialCachedMusic,
          )
        coroutineScope {
          val musicDeferred = async {
            val online = runCatching {
              repository.fetchOnlineMusicWithCache("YouTube Music", q, _onlineMusicLanguage.value).tracks
            }.getOrDefault(instantMusicCache)
            val offlineMatches =
              offlineTracks.value.filter {
                it.title.contains(q, ignoreCase = true) ||
                  it.artist.contains(q, ignoreCase = true) ||
                  it.album.contains(q, ignoreCase = true)
              }
            (offlineMatches + online).distinctBy { it.id }
          }
          val moviesDeferred = async {
            val online = runCatching { repository.fetchOnlineMovies(q) }.getOrDefault(emptyList())
            val offlineMatches = offlineVideos.value.filter { it.title.contains(q, ignoreCase = true) }
            (offlineMatches + online).distinctBy { it.id }
          }
          val booksDeferred = async {
            if (com.example.reader.BookContentFilter.isExcludedText(q)) emptyList()
            else runCatching { repository.fetchOnlineBooks("Trending Books", q) }.getOrDefault(emptyList())
          }
          val audiobooksDeferred = async {
            if (com.example.reader.BookContentFilter.isExcludedText(q)) emptyList()
            else runCatching { repository.fetchAudiobooks("Fiction", q) }.getOrDefault(emptyList())
          }

          val musicRes = musicDeferred.await()
          val movieRes = moviesDeferred.await()
          val bookRes = booksDeferred.await()
          val audioRes = audiobooksDeferred.await()

          _unifiedOnlineSearch.value =
            UnifiedOnlineSearchState(
              query = q,
              isSearching = false,
              music = musicRes,
              movies = movieRes,
              books = bookRes,
              audiobooks = audioRes,
            )
        }
      }
  }

  fun clearUnifiedSearch() {
    unifiedSearchJob?.cancel()
    _unifiedOnlineSearch.value = UnifiedOnlineSearchState()
  }

  fun loadBooksCatalog(section: String, search: String = "") {
    _bookSection.value = section
    if (com.example.reader.BookContentFilter.isExcludedText(search)) {
      _onlineBooksResults.value = emptyList()
      _booksError.value = "No matching books available in this library."
      _isLoadingBooks.value = false
      return
    }
    viewModelScope.launch {
      _isLoadingBooks.value = true
      _booksError.value = null
      runCatching { repository.fetchOnlineBooks(section, search) }
        .onSuccess { list ->
          if (list.isNotEmpty()) {
            _onlineBooksResults.value = list
          } else {
            _onlineBooksResults.value = repository.getCachedBooksFallback(section, search)
            _booksError.value = "Showing offline/cached classics. Tap Retry for more online titles."
          }
        }
        .onFailure { err ->
          _onlineBooksResults.value = repository.getCachedBooksFallback(section, search)
          _booksError.value = err.localizedMessage ?: "Network unavailable — showing offline classics."
        }
      _isLoadingBooks.value = false
    }
  }

  fun loadAudiobooks(genre: String, search: String = "") {
    if (com.example.reader.BookContentFilter.isExcludedText(search)) {
      _audiobookResults.value = emptyList()
      _booksError.value = "No matching audiobooks available in this library."
      _isLoadingBooks.value = false
      return
    }
    viewModelScope.launch {
      _isLoadingBooks.value = true
      _booksError.value = null
      runCatching { repository.fetchAudiobooks(genre, search) }
        .onSuccess { list ->
          _audiobookResults.value = list
          if (list.isEmpty()) {
            _booksError.value = "No audiobooks matched '$genre'. Try another genre or search."
          }
        }
        .onFailure { err ->
          _booksError.value = err.localizedMessage ?: "Unable to reach audiobook catalog."
        }
      _isLoadingBooks.value = false
    }
  }

  fun importAudioFiles(uris: List<Uri>) {
    if (uris.isEmpty()) return
    val cr = getApplication<Application>().contentResolver
    uris.forEach { uri ->
      runCatching { cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    viewModelScope.launch {
      val count = repository.importAudioUris(uris, "Selected Audio")
      _statusBanner.value =
        if (count > 0) "Added $count songs (>= 1 min) to Offline Library"
        else "No songs >= 1 min found in selection"
    }
  }

  fun scanAudioFolderTree(treeUri: Uri) {
    val ctx = getApplication<Application>()
    runCatching {
      ctx.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    updateSettings { it.copy(musicFolderTreeUri = treeUri.toString()) }
    viewModelScope.launch {
      _statusBanner.value = "Scanning folder for songs (>= 1 min)..."
      val audioUris =
        withContext(Dispatchers.IO) {
          val found = mutableListOf<Uri>()
          val root = DocumentFile.fromTreeUri(ctx, treeUri)
          fun walk(dir: DocumentFile?, depth: Int) {
            if (dir == null || depth > 4) return
            dir.listFiles().forEach { child ->
              if (child.isDirectory) {
                walk(child, depth + 1)
              } else {
                val type = child.type ?: ""
                val name = child.name ?: ""
                if (
                  type.startsWith("audio/") ||
                    name.endsWith(".mp3", true) ||
                    name.endsWith(".m4a", true) ||
                    name.endsWith(".flac", true) ||
                    name.endsWith(".wav", true) ||
                    name.endsWith(".ogg", true)
                ) {
                  found.add(child.uri)
                }
              }
            }
          }
          walk(root, 0)
          found
        }
      val folderName = DocumentFile.fromTreeUri(ctx, treeUri)?.name ?: "Music Folder"
      val added = repository.importAudioUris(audioUris, folderName)
      _statusBanner.value = "Scanned '$folderName': $added songs (>= 1 min) added"
    }
  }

  fun importVideoFiles(uris: List<Uri>) {
    if (uris.isEmpty()) return
    val cr = getApplication<Application>().contentResolver
    uris.forEach { uri ->
      runCatching { cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
    viewModelScope.launch {
      val count = repository.importVideoUris(uris, "Selected Videos")
      _statusBanner.value = if (count > 0) "Added $count videos to MX Pro Library" else "No readable video found"
    }
  }

  fun scanVideoFolderTree(treeUri: Uri) {
    val ctx = getApplication<Application>()
    runCatching {
      ctx.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    viewModelScope.launch {
      _statusBanner.value = "Scanning folder for videos..."
      val videoUris =
        withContext(Dispatchers.IO) {
          val found = mutableListOf<Uri>()
          val root = DocumentFile.fromTreeUri(ctx, treeUri)
          fun walk(dir: DocumentFile?, depth: Int) {
            if (dir == null || depth > 4) return
            dir.listFiles().forEach { child ->
              if (child.isDirectory) {
                walk(child, depth + 1)
              } else {
                val type = child.type ?: ""
                val name = child.name ?: ""
                if (
                  type.startsWith("video/") ||
                    name.endsWith(".mp4", true) ||
                    name.endsWith(".mkv", true) ||
                    name.endsWith(".webm", true) ||
                    name.endsWith(".avi", true) ||
                    name.endsWith(".mov", true)
                ) {
                  found.add(child.uri)
                }
              }
            }
          }
          walk(root, 0)
          found
        }
      val folderName = DocumentFile.fromTreeUri(ctx, treeUri)?.name ?: "Videos"
      val added = repository.importVideoUris(videoUris, folderName)
      _statusBanner.value = "Scanned '$folderName': $added videos ready in MX Pro"
    }
  }

  fun loadOnlineMovies(search: String = "") {
    viewModelScope.launch {
      _isLoadingOnlineVideos.value = true
      runCatching { repository.fetchOnlineMovies(search) }
      _isLoadingOnlineVideos.value = false
    }
  }

  fun playDirectVideoUrl(title: String, streamUrl: String, onReady: (VideoEntity) -> Unit) {
    val cleanUrl = streamUrl.trim()
    if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
      _statusBanner.value = "Enter a valid http:// or https:// video stream URL"
      return
    }
    viewModelScope.launch {
      val video = repository.addCustomOnlineVideo(title, cleanUrl)
      onReady(video)
    }
  }

  fun saveVideoProgress(videoId: String, positionMs: Long) {
    viewModelScope.launch { repository.saveVideoProgress(videoId, positionMs) }
  }

  fun saveVideoSubtitle(videoId: String, subtitleUri: String?) {
    viewModelScope.launch { repository.saveVideoSubtitle(videoId, subtitleUri) }
  }

  fun deleteVideo(videoId: String) {
    viewModelScope.launch { repository.deleteVideo(videoId) }
  }

  fun importLocalBook(uri: Uri, onImported: (BookEntity) -> Unit) {
    viewModelScope.launch {
      val book = repository.importLocalBook(uri)
      if (book != null) {
        _statusBanner.value = "Imported '${book.title}' (${book.format}) to Offline Books"
        onImported(book)
      } else {
        _statusBanner.value = "Could not import selected document"
      }
    }
  }

  fun downloadBook(book: BookEntity, onComplete: ((BookEntity) -> Unit)? = null) {
    if (_downloadProgress.value.containsKey(book.id)) return
    viewModelScope.launch {
      _downloadProgress.value = _downloadProgress.value + (book.id to 0.05f)
      val res =
        repository.downloadBookFile(book) { pct ->
          _downloadProgress.value = _downloadProgress.value + (book.id to pct)
        }
      _downloadProgress.value = _downloadProgress.value - book.id
      res
        .onSuccess { updated ->
          _onlineBooksResults.value = _onlineBooksResults.value.map { if (it.id == updated.id) updated else it }
          _audiobookResults.value = _audiobookResults.value.map { if (it.id == updated.id) updated else it }
          if (_activeReaderBook.value?.id == updated.id) {
            _activeReaderBook.value = updated
          }
          _statusBanner.value = "Ready: '${updated.title}' saved for offline reading"
          onComplete?.invoke(updated)
        }
        .onFailure { err ->
          _statusBanner.value = err.localizedMessage ?: "Download failed"
        }
    }
  }

  fun openOrDownloadBook(book: BookEntity, onReadyToRead: (BookEntity) -> Unit) {
    val fileOk = book.isDownloaded && book.localFilePath != null && java.io.File(book.localFilePath).let { it.exists() && it.length() > 0L }
    if (fileOk) {
      openBookInReader(book)
      onReadyToRead(book)
    } else {
      downloadBook(book) { updated ->
        openBookInReader(updated)
        onReadyToRead(updated)
      }
    }
  }

  fun deleteDownloadedBook(book: BookEntity) {
    viewModelScope.launch {
      repository.deleteDownloadedBook(book)
      _onlineBooksResults.value =
        _onlineBooksResults.value.map {
          if (it.id == book.id) it.copy(isDownloaded = false, localFilePath = null) else it
        }
      _statusBanner.value = "Removed '${book.title}' from offline storage"
    }
  }

  fun openBookInReader(book: BookEntity) {
    _activeReaderBook.value = book
    viewModelScope.launch {
      repository.updateBookProgress(book.id, book.lastReadPage, book.lastReadChapter, book.totalPagesOrChapters)
      prefs.update { it.copy(lastBookId = book.id) }
    }
  }

  fun saveReaderProgress(bookId: String, page: Int, chapter: Int, total: Int) {
    viewModelScope.launch {
      repository.updateBookProgress(bookId, page, chapter, total)
    }
  }

  fun playAudiobook(book: BookEntity) {
    val sourceUri = book.localFilePath ?: book.audiobookStreamUrlsJson ?: book.downloadUrl ?: return
    val track =
      TrackEntity(
        id = "ab_${book.id}",
        title = book.title,
        artist = book.author,
        album = "LibriVox Audiobook",
        folder = "Audiobooks",
        durationMs = 0L,
        mediaUri = sourceUri,
        artworkUri = book.coverUrl,
        isOnline = book.localFilePath == null,
        category = book.category,
        language = book.language,
      )
    playerManager.playTracks(listOf(track), 0)
  }

  fun playTrackList(tracks: List<TrackEntity>, index: Int) {
    playerManager.playTracks(tracks, index)
  }

  fun playAiSuggestedMix(startIndex: Int = 0) {
    val mix =
      _aiSuggestedTracks.value.ifEmpty {
        (favoriteTracks.value + recentlyPlayedTracks.value + _onlineMusicResults.value + offlineTracks.value)
          .distinctBy { it.id }
      }
    if (mix.isEmpty()) {
      _statusBanner.value = "No songs loaded yet — search online or add offline music"
      return
    }
    playerManager.setShuffleMode(ShuffleMode.AI_SMART)
    playerManager.playTracks(mix, startIndex.coerceIn(0, mix.lastIndex))
  }

  fun setShuffleMode(mode: ShuffleMode) {
    playerManager.setShuffleMode(mode)
    _statusBanner.value =
      when (mode) {
        ShuffleMode.OFF -> "Sequential Auto-Next active"
        ShuffleMode.NORMAL -> "Normal Shuffle active (next song pre-buffered)"
        ShuffleMode.AI_SMART -> "AI Shuffle active — queued songs you love"
      }
  }

  fun setAutoNextEnabled(enabled: Boolean) {
    playerManager.setAutoNextEnabled(enabled)
  }

  fun playFromJson(
    rawJson: String,
    forceHandsFree: Boolean = false,
    onOpenHandsFree: () -> Unit,
  ): String? {
    val result = com.example.media.JsonSongParser.parseJson(rawJson)
    return result.fold(
      onSuccess = { cmd ->
        val hasSettingsUpdate =
          cmd.visualizerSceneIndex != null ||
            cmd.scenicIndex != null ||
            cmd.weatherCondition != null ||
            cmd.autoTimeWeather != null
        if (hasSettingsUpdate) {
          updateSettings { cur ->
            val nextAuto =
              when {
                cmd.autoTimeWeather != null -> cmd.autoTimeWeather
                cmd.scenicIndex != null -> false
                cmd.weatherCondition != null -> true
                else -> cur.autoScenicByTimeWeather
              }
            cur.copy(
              visualizerSceneIndex = cmd.visualizerSceneIndex ?: cur.visualizerSceneIndex,
              autoScenicByTimeWeather = nextAuto,
              scenicBackgroundIndex = cmd.scenicIndex ?: cur.scenicBackgroundIndex,
              weatherCondition = cmd.weatherCondition ?: cur.weatherCondition,
            )
          }
        }
        _handsFreeTouchLocked.value = cmd.touchLockOnOpen
        if (cmd.announceOnPlay) {
          _handsFreeAutoAnnounce.value = true
        }
        playerManager.playTracks(cmd.tracks, 0)
        _statusBanner.value = "Playing ${cmd.tracks.size} song(s) from JSON"
        if (cmd.openHandsFreeMode || forceHandsFree) {
          onOpenHandsFree()
        }
        null
      },
      onFailure = { err ->
        err.localizedMessage ?: "Invalid JSON song format"
      },
    )
  }

  fun runJunoCommand(
    parsed: JunoParsedResult,
    onNavigate: (MmsRoute) -> Unit,
    onOutcome: (JunoExecutionOutcome) -> Unit,
  ) {
    viewModelScope.launch {
      val outcome = executeJunoCommand(parsed, onNavigate)
      onOutcome(outcome)
    }
  }

  suspend fun executeJunoCommand(
    parsed: JunoParsedResult,
    onNavigate: (MmsRoute) -> Unit,
  ): JunoExecutionOutcome {
    val lang = parsed.detectedLanguage
    return when (val intent = parsed.intent) {
      JunoIntent.WakeOnly ->
        JunoExecutionOutcome(true, junoReply(lang, "Yes, listening.", "হ্যাঁ, বলো শুনছি।", "हाँ, बोलिए सुन रही हूँ।"), lang)

      JunoIntent.GoToSleep -> {
        JunoWakeService.pauseBurstForDirectCommand(false)
        JunoExecutionOutcome(
          true,
          junoReply(lang, "Sleeping. Call Hey Juno or Hey Mike anytime.", "ঘুমোচ্ছি। প্রয়োজনে আবার ডাকো।", "स्लीप मोड में जा रही हूँ।"),
          lang,
        )
      }

      JunoIntent.StopListening -> {
        JunoCoordinator.stopAllListening()
        JunoExecutionOutcome(true, junoReply(lang, "Stopped listening.", "শোনা বন্ধ করেছি।", "सुनना बंद कर दिया है।"), lang)
      }

      JunoIntent.PlayOfflineMusic -> {
        val list = offlineTracks.value
        if (list.isEmpty()) {
          JunoExecutionOutcome(
            false,
            junoReply(
              lang,
              "No offline songs found in your library.",
              "আপনার লাইব্রেরিতে কোনো অফলাইন গান পাওয়া যায়নি।",
              "आपकी लाइब्रेरी में कोई ऑफलाइन गाना नहीं मिला।",
            ),
            lang,
          )
        } else {
          playerManager.playTracks(list, 0)
          JunoExecutionOutcome(
            true,
            junoReply(lang, "Playing your offline music.", "আপনার অফলাইন গান চালাচ্ছি।", "आपका ऑफलाइन संगीत चला रही हूँ।"),
            lang,
          )
        }
      }

      JunoIntent.PlayMusic -> {
        var list = offlineTracks.value
        if (list.isEmpty()) {
          list = onlineMusicResults.value
        }
        if (list.isEmpty()) {
          list = runCatching { repository.fetchOnlineMusic("Trending", "") }.getOrDefault(emptyList())
          if (list.isNotEmpty()) _onlineMusicResults.value = list
        }
        if (list.isEmpty()) {
          JunoExecutionOutcome(
            false,
            junoReply(lang, "No songs available to play right now.", "এই মুহূর্তে চালানোর মতো কোনো গান নেই।", "अभी चलाने के लिए कोई गाना उपलब्ध नहीं है।"),
            lang,
          )
        } else {
          playerManager.playTracks(list, 0)
          JunoExecutionOutcome(
            true,
            junoReply(lang, "Playing your music.", "আপনার গান চালাচ্ছি।", "आपका संगीत चला रही हूँ।"),
            lang,
          )
        }
      }

      is JunoIntent.PlaySearch -> handleJunoSearch(intent.query, autoPlay = true, lang = lang, onNavigate = onNavigate)
      is JunoIntent.SearchMusic -> handleJunoSearch(intent.query, autoPlay = false, lang = lang, onNavigate = onNavigate)

      JunoIntent.Pause -> {
        if (playerManager.pause()) {
          JunoExecutionOutcome(true, junoReply(lang, "Paused music.", "গান থামানো হয়েছে।", "गाना रोक दिया गया है।"), lang)
        } else {
          JunoExecutionOutcome(false, junoReply(lang, "No music is loaded to pause.", "থামানোর মতো কোনো গান চলছে না।", "रोकने के लिए कोई गाना नहीं चल रहा है।"), lang)
        }
      }

      JunoIntent.Resume -> {
        if (playerManager.resume()) {
          JunoExecutionOutcome(true, junoReply(lang, "Resuming your music.", "গান আবার চালাচ্ছি।", "गाना फिर से चला रही हूँ।"), lang)
        } else {
          JunoExecutionOutcome(false, junoReply(lang, "No song is loaded to resume.", "আবার চালানোর মতো কোনো গান নেই।", "फिर से चलाने के लिए कोई गाना नहीं है।"), lang)
        }
      }

      JunoIntent.NextSong -> {
        if (playerManager.nextTrack()) {
          JunoExecutionOutcome(true, junoReply(lang, "Playing next song.", "পরের গান চালাচ্ছি।", "अगला गाना चला रही हूँ।"), lang)
        } else {
          JunoExecutionOutcome(false, junoReply(lang, "No next song in the queue.", "কিউতে আর কোনো পরের গান নেই।", "कतार में कोई अगला गाना नहीं है।"), lang)
        }
      }

      JunoIntent.PreviousSong -> {
        if (playerManager.previousTrack()) {
          JunoExecutionOutcome(true, junoReply(lang, "Playing previous song.", "আগের গান চালাচ্ছি।", "पिछला गाना चला रही हूँ।"), lang)
        } else {
          JunoExecutionOutcome(false, junoReply(lang, "No previous song in the queue.", "আগের কোনো গান নেই।", "कोई पिछला गाना नहीं है।"), lang)
        }
      }

      JunoIntent.VolumeUp -> {
        val (ok, pct) = JunoCoordinator.adjustMediaVolume(+2)
        if (ok) JunoExecutionOutcome(true, junoReply(lang, "Volume raised to $pct%.", "ভলিউম $pct% করা হয়েছে।", "वॉल्यूम $pct% किया गया।"), lang)
        else JunoExecutionOutcome(false, "Unable to change volume.", lang)
      }

      JunoIntent.VolumeDown -> {
        val (ok, pct) = JunoCoordinator.adjustMediaVolume(-2)
        if (ok) JunoExecutionOutcome(true, junoReply(lang, "Volume lowered to $pct%.", "ভলিউম কমিয়ে $pct% করা হয়েছে।", "वॉल्यूम कम करके $pct% किया गया।"), lang)
        else JunoExecutionOutcome(false, "Unable to change volume.", lang)
      }

      JunoIntent.VolumeMute -> {
        val (ok, _) = JunoCoordinator.adjustMediaVolume(0, mute = true)
        if (ok) JunoExecutionOutcome(true, junoReply(lang, "Volume muted.", "সাউন্ড মিউট করা হয়েছে।", "आवाज़ म्यूट कर दी गई है।"), lang)
        else JunoExecutionOutcome(false, "Unable to mute volume.", lang)
      }

      JunoIntent.OpenEqualizer -> {
        onNavigate(MmsRoute.EQUALIZER)
        JunoExecutionOutcome(true, junoReply(lang, "Opening equalizer.", "ইকুয়ালাইজার খুলছি।", "इक्वलाइज़र खोल रही हूँ।"), lang)
      }

      JunoIntent.OpenVideos -> {
        onNavigate(MmsRoute.MOVIES)
        JunoExecutionOutcome(true, junoReply(lang, "Opening video player.", "ভিডিও প্লেয়ার খুলছি।", "वीडियो प्लेयर खोल रही हूँ।"), lang)
      }

      JunoIntent.OpenOfflineLibrary -> {
        onNavigate(MmsRoute.OFFLINE_MUSIC)
        JunoExecutionOutcome(true, junoReply(lang, "Opening your music library.", "মিউজিক লাইব্রেরি খুলছি।", "आपकी म्यूजिक लाइब्रेरी खोल रही हूँ।"), lang)
      }

      JunoIntent.OpenOnlineLibrary -> {
        onNavigate(MmsRoute.ONLINE_MUSIC)
        JunoExecutionOutcome(true, junoReply(lang, "Opening online music.", "অনলাইন মিউজিক খুলছি।", "ऑनलाइन म्यूजिक खोल रही हूँ।"), lang)
      }

      JunoIntent.OpenVisualizer -> {
        onNavigate(MmsRoute.VISUALIZER)
        JunoExecutionOutcome(true, junoReply(lang, "Opening Vizz visualizer.", "ভিজুয়ালাইজার খুলছি।", "विजुअलाइज़र खोल रही हूँ।"), lang)
      }

      JunoIntent.OpenHandsFree -> {
        onNavigate(MmsRoute.HANDS_FREE)
        JunoExecutionOutcome(true, junoReply(lang, "Opening hands-free lock mode.", "হ্যান্ডস-ফ্রি মোড খুলছি।", "हैंड्स-फ्री मोड खोल रही हूँ।"), lang)
      }

      JunoIntent.OpenBooks -> {
        onNavigate(MmsRoute.EBOOKS)
        JunoExecutionOutcome(true, junoReply(lang, "Opening eBooks library.", "ইবুক লাইব্রেরি খুলছি।", "ई-बुक लाइब्रेरी खोल रही हूँ।"), lang)
      }

      JunoIntent.OpenAudiobooks -> {
        onNavigate(MmsRoute.AUDIOBOOKS)
        JunoExecutionOutcome(true, junoReply(lang, "Opening audiobooks.", "অডিওবুক খুলছি।", "ऑडियोबुक खोल रही हूँ।"), lang)
      }

      JunoIntent.OpenSettings -> {
        onNavigate(MmsRoute.SETTINGS)
        JunoExecutionOutcome(true, junoReply(lang, "Opening settings.", "সেটিংস খুলছি।", "सेटिंग्स खोल रही हूँ।"), lang)
      }

      JunoIntent.GoHome -> {
        onNavigate(MmsRoute.HOME)
        JunoExecutionOutcome(true, junoReply(lang, "Opening MMS Home.", "হোম স্ক্রিন খুলছি।", "होम स्क्रीन खोल रही हूँ।"), lang)
      }

      is JunoIntent.Unknown -> {
        JunoExecutionOutcome(
          false,
          junoReply(
            lang,
            "Couldn't understand \"${intent.rawText}\". Try Play music, Pause, Open equalizer, or Open my videos.",
            "\"${intent.rawText}\" বুঝতে পারিনি। বলুন: গান চালাও, থামাও, বা ইকুয়ালাইজার খোলো।",
            "\"${intent.rawText}\" समझ नहीं आया। बोलें: गाना चलाओ, रोको, या इक्वलाइज़र खोलो।",
          ),
          lang,
        )
      }
    }
  }

  private suspend fun handleJunoSearch(
    query: String,
    autoPlay: Boolean,
    lang: String,
    onNavigate: (MmsRoute) -> Unit,
  ): JunoExecutionOutcome {
    val offlineMatches =
      offlineTracks.value.filter {
        it.title.contains(query, ignoreCase = true) ||
          it.artist.contains(query, ignoreCase = true) ||
          it.album.contains(query, ignoreCase = true)
      }

    val onlineResult = runCatching { repository.fetchOnlineMusic("Trending", query) }
    val onlineMatches = onlineResult.getOrDefault(emptyList())
    if (onlineMatches.isNotEmpty()) {
      _onlineMusicCategory.value = "Trending"
      _onlineMusicResults.value = onlineMatches
      _onlineMusicError.value = null
    }

    val combined = (offlineMatches + onlineMatches).distinctBy { it.id }
    if (combined.isEmpty()) {
      val reason =
        if (onlineResult.isFailure) "Unable to search online for \"$query\" (check internet or offline songs)."
        else "No songs found for \"$query\"."
      return JunoExecutionOutcome(false, reason, lang)
    }

    return if (autoPlay) {
      playerManager.playTracks(combined, 0)
      JunoExecutionOutcome(true, "Playing ${combined.first().title}.", lang)
    } else {
      onNavigate(MmsRoute.ONLINE_MUSIC)
      JunoExecutionOutcome(true, "Found ${combined.size} song(s) for $query.", lang)
    }
  }

  private fun junoReply(lang: String, en: String, bn: String, hi: String): String {
    return when (lang) {
      "bn" -> bn
      "hi" -> hi
      else -> en
    }
  }

  fun toggleFavorite(track: TrackEntity) {
    viewModelScope.launch {
      repository.toggleFavorite(track.id, !track.isFavorite)
    }
  }

  fun createPlaylistAndAdd(name: String, track: TrackEntity?) {
    if (name.isBlank()) return
    viewModelScope.launch {
      val id = repository.createPlaylist(name.trim())
      if (track != null) {
        repository.addTrackToPlaylist(id, track)
        _statusBanner.value = "Added '${track.title}' to '$name'"
      } else {
        _statusBanner.value = "Playlist '$name' created"
      }
    }
  }

  fun addTrackToPlaylist(playlistId: Long, playlistName: String, track: TrackEntity) {
    viewModelScope.launch {
      repository.addTrackToPlaylist(playlistId, track)
      _statusBanner.value = "Added '${track.title}' to '$playlistName'"
    }
  }

  fun applyVisualizerPreset(preset: VisualizerPreset) {
    updateSettings {
      it.copy(
        visualizerPreset = preset,
        visualizerSensitivity = preset.sensitivity,
        visualizerBassResponse = preset.bassBoost,
        visualizerMotionIntensity = preset.motionIntensity,
      )
    }
  }

  fun applySpatialMode(mode: SpatialSoundMode) {
    SharedAudioEngine.equalizerController.setSpatialMode(mode)
    _statusBanner.value = "Sound Environment: ${mode.title}"
  }

  fun saveCustomEqPreset() {
    val csv = SharedAudioEngine.equalizerController.serializeBandsCsv()
    SharedAudioEngine.equalizerController.applyPreset("Custom", csv)
    updateSettings { it.copy(eqPresetName = "Custom", eqCustomBandsCsv = csv) }
    _statusBanner.value = "Saved custom Equalizer preset"
  }

  fun observeAnnotations(bookId: String) = repository.observeAnnotations(bookId)

  fun addBookmark(bookId: String, chapter: Int, pageOrPara: Int, snippet: String) {
    viewModelScope.launch {
      repository.addAnnotation(bookId, chapter, pageOrPara, snippet.take(120), isBookmark = true, isHighlight = false)
      _statusBanner.value = "Bookmark saved"
    }
  }

  fun addHighlight(bookId: String, chapter: Int, pageOrPara: Int, snippet: String) {
    viewModelScope.launch {
      repository.addAnnotation(bookId, chapter, pageOrPara, snippet.take(200), isBookmark = false, isHighlight = true)
      _statusBanner.value = "Paragraph highlighted"
    }
  }

  fun deleteAnnotation(ann: BookAnnotationEntity) {
    viewModelScope.launch { repository.deleteAnnotation(ann.id) }
  }

  override fun onCleared() {
    playerManager.release()
    super.onCleared()
  }
}
