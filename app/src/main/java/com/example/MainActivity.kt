package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.juno.JunoAssistantSheet
import com.example.juno.JunoCoordinator
import com.example.tts.StoryVoiceEngine
import com.example.ui.MmsViewModel
import com.example.ui.components.HandsFreeOnboardingDialog
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.MmsNavigationBubble
import com.example.ui.components.MmsRoute
import com.example.ui.components.ScenicBackgroundCanvas
import com.example.ui.components.resolveAutoScenicIndex
import com.example.ui.screens.BooksHubScreen
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.HandsFreeLockScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MoviesScreen
import com.example.ui.screens.MusicPlayerScreen
import com.example.ui.screens.OfflineMusicScreen
import com.example.ui.screens.OnlineMusicScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VisualizerScreen
import com.example.ui.theme.MmsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope
import java.util.Calendar

private const val ROUTE_READER = "READER"

class MainActivity : ComponentActivity() {
  private val pendingRouteState = mutableStateOf<String?>(null)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    pendingRouteState.value = intent?.getStringExtra(com.example.media.PlaybackService.EXTRA_OPEN_ROUTE)
    setContent {
      val vm: MmsViewModel = viewModel()
      val requestedRoute by pendingRouteState
      MmsAppRoot(
        vm = vm,
        requestedRoute = requestedRoute,
        onConsumeRequestedRoute = { pendingRouteState.value = null },
      )
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    val target = intent.getStringExtra(com.example.media.PlaybackService.EXTRA_OPEN_ROUTE)
    if (!target.isNullOrBlank()) {
      pendingRouteState.value = target
    }
  }
}

@Composable
fun MmsAppRoot(
  vm: MmsViewModel,
  requestedRoute: String? = null,
  onConsumeRequestedRoute: () -> Unit = {},
) {
  val context = LocalContext.current
  val settings by vm.settings.collectAsStateWithLifecycle()
  val offlineTracks by vm.offlineTracks.collectAsStateWithLifecycle()
  val onlineMusicResults by vm.onlineMusicResults.collectAsStateWithLifecycle()
  val cachedOnlineSongs by vm.cachedOnlineSongs.collectAsStateWithLifecycle()
  val recentMusicSearches by vm.recentMusicSearches.collectAsStateWithLifecycle()
  val isOnlineMusicFromCache by vm.isOnlineMusicFromCache.collectAsStateWithLifecycle()
  val onlineMusicCategory by vm.onlineMusicCategory.collectAsStateWithLifecycle()
  val onlineMusicLanguage by vm.onlineMusicLanguage.collectAsStateWithLifecycle()
  val onlineMusicSearchQuery by vm.onlineMusicSearchQuery.collectAsStateWithLifecycle()
  val isLoadingOnlineMusic by vm.isLoadingOnlineMusic.collectAsStateWithLifecycle()
  val onlineMusicError by vm.onlineMusicError.collectAsStateWithLifecycle()
  val offlineVideos by vm.offlineVideos.collectAsStateWithLifecycle()
  val onlineVideos by vm.onlineVideos.collectAsStateWithLifecycle()
  val isLoadingOnlineVideos by vm.isLoadingOnlineVideos.collectAsStateWithLifecycle()
  val favoriteTracks by vm.favoriteTracks.collectAsStateWithLifecycle()
  val recentlyPlayed by vm.recentlyPlayedTracks.collectAsStateWithLifecycle()
  val playlists by vm.playlists.collectAsStateWithLifecycle()
  val downloadedBooks by vm.downloadedBooks.collectAsStateWithLifecycle()
  val recentlyReadBooks by vm.recentlyReadBooks.collectAsStateWithLifecycle()
  val onlineBooksResults by vm.onlineBooksResults.collectAsStateWithLifecycle()
  val audiobookResults by vm.audiobookResults.collectAsStateWithLifecycle()
  val bookSection by vm.bookSection.collectAsStateWithLifecycle()
  val isLoadingBooks by vm.isLoadingBooks.collectAsStateWithLifecycle()
  val booksError by vm.booksError.collectAsStateWithLifecycle()
  val downloadProgress by vm.downloadProgress.collectAsStateWithLifecycle()
  val playbackState by vm.playbackState.collectAsStateWithLifecycle()
  val fftSnapshot by vm.fftFlow.collectAsStateWithLifecycle()
  val eqState by vm.equalizerState.collectAsStateWithLifecycle()
  val storyVoiceState by vm.storyVoiceState.collectAsStateWithLifecycle()
  val activeReaderBook by vm.activeReaderBook.collectAsStateWithLifecycle()
  val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()
  val handsFreeTouchLocked by vm.handsFreeTouchLocked.collectAsStateWithLifecycle()
  val handsFreeAutoAnnounce by vm.handsFreeAutoAnnounce.collectAsStateWithLifecycle()
  val locationLocalHour by vm.locationLocalHour.collectAsStateWithLifecycle()
  val locationIsDay by vm.locationIsDay.collectAsStateWithLifecycle()
  val aiSuggestedTracks by vm.aiSuggestedTracks.collectAsStateWithLifecycle()
  val unifiedSearch by vm.unifiedOnlineSearch.collectAsStateWithLifecycle()
  var pendingMovieToPlay by remember { mutableStateOf<com.example.data.local.VideoEntity?>(null) }

  val settingsLoaded by vm.settingsLoaded.collectAsStateWithLifecycle()
  var showHandsFreeGuideManual by remember { mutableStateOf(false) }
  var pendingOpenHandsFreeAfterMic by remember { mutableStateOf(false) }

  // Request POST_NOTIFICATIONS on Android 13+ for foreground playback & Story Voice notifications
  val notifLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  val locationPermLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        vm.syncLiveLocationWeather(userInitiated = true)
      } else {
        vm.updateSettings { it.copy(liveLocationWeatherEnabled = false) }
        vm.showMessage("Location declined — using device time & manual weather")
      }
    }

  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: MmsRoute.HOME.name

  fun navigateTo(route: MmsRoute) {
    val target = if (route == MmsRoute.SOUND_ENV) MmsRoute.EQUALIZER.name else route.name
    if (currentRoute != target) {
      navController.navigate(target) {
        launchSingleTop = true
      }
    }
  }

  LaunchedEffect(requestedRoute) {
    val routeName = requestedRoute ?: return@LaunchedEffect
    val match = MmsRoute.entries.firstOrNull { it.name == routeName }
    if (match != null) {
      navigateTo(match)
    }
    onConsumeRequestedRoute()
  }

  val handsFreeMicLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
      JunoCoordinator.refreshPermissionsAndAvailability()
      if (granted) {
        val started = JunoCoordinator.enableBackgroundWake(true)
        vm.updateSettings {
          it.copy(
            hasCompletedHandsFreeOnboarding = true,
            handsFreeVoiceWakePreferred = started,
          )
        }
        vm.showMessage("Mic enabled! Say \"Hey Mike\" or \"Hey Juno\" for Hands-Free Mode")
        if (pendingOpenHandsFreeAfterMic) {
          navigateTo(MmsRoute.HANDS_FREE)
        }
      } else {
        vm.updateSettings {
          it.copy(
            hasCompletedHandsFreeOnboarding = true,
            handsFreeVoiceWakePreferred = false,
          )
        }
        vm.showMessage("Microphone permission needed for voice wake. Enable anytime via Voice Assistant.")
      }
      pendingOpenHandsFreeAfterMic = false
      showHandsFreeGuideManual = false
    }

  fun enableHandsFreeAndMic(openHandsFreeScreen: Boolean) {
    val hasMic =
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    if (hasMic) {
      val started = JunoCoordinator.enableBackgroundWake(true)
      vm.updateSettings {
        it.copy(
          hasCompletedHandsFreeOnboarding = true,
          handsFreeVoiceWakePreferred = started,
        )
      }
      vm.showMessage("Mic & Hands-Free ready — say \"Hey Mike\" or \"Hey Juno\"")
      showHandsFreeGuideManual = false
      if (openHandsFreeScreen) {
        navigateTo(MmsRoute.HANDS_FREE)
      }
    } else {
      pendingOpenHandsFreeAfterMic = openHandsFreeScreen
      handsFreeMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  fun requestLiveLocationSync() {
    if (com.example.data.remote.LocationWeatherRepository.hasLocationPermission(context)) {
      vm.syncLiveLocationWeather(userInitiated = true)
    } else {
      locationPermLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
  }

  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(statusBanner) {
    val msg = statusBanner ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    vm.clearBanner()
  }

  var currentHour by remember { mutableStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) }
  LaunchedEffect(Unit) {
    while (true) {
      currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
      delay(60_000L)
    }
  }

  // Refresh real weather & location local hour/isDay automatically on launch and every 30 min
  LaunchedEffect(settings.liveLocationWeatherEnabled, settings.autoScenicByTimeWeather) {
    if (!settings.liveLocationWeatherEnabled || !settings.autoScenicByTimeWeather) return@LaunchedEffect
    while (true) {
      vm.syncLiveLocationWeather(userInitiated = false)
      delay(30 * 60_000L)
    }
  }

  val effectiveHour = locationLocalHour ?: currentHour
  val activeScenicIndex =
    if (settings.autoScenicByTimeWeather) {
      resolveAutoScenicIndex(settings.weatherCondition, effectiveHour, locationIsDay)
    } else {
      settings.scenicBackgroundIndex
    }

  val isImmersiveRoute =
    currentRoute == MmsRoute.MOVIES.name ||
      currentRoute == ROUTE_READER ||
      currentRoute == MmsRoute.NOW_PLAYING.name ||
      currentRoute == MmsRoute.HANDS_FREE.name

  fun cycleWeatherMode() {
    val modes = listOf("Clear", "Hot", "Cold", "Rainy", "Storm", "Snow", "Cloudy", "Windy")
    val nextIdx = (modes.indexOfFirst { it.equals(settings.weatherCondition, true) } + 1) % modes.size
    vm.updateSettings { it.copy(autoScenicByTimeWeather = true, weatherCondition = modes[nextIdx]) }
  }

  val junoState by JunoCoordinator.state.collectAsStateWithLifecycle()
  var showJunoSheet by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    JunoCoordinator.init(context)
  }

  LaunchedEffect(settingsLoaded) {
    if (settingsLoaded && settings.handsFreeVoiceWakePreferred) {
      JunoCoordinator.init(context)
      val hasMic =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
      if (hasMic && !junoState.backgroundWakeEnabled) {
        JunoCoordinator.enableBackgroundWake(true)
      }
    }
  }

  LaunchedEffect(vm, navController) {
    JunoCoordinator.attachExecutor(
      dispatcher = { block -> vm.viewModelScope.launch { block() } },
      executor = { parsed, onOutcome ->
        val outcome = vm.executeJunoCommand(parsed) { route -> navigateTo(route) }
        onOutcome(outcome)
      },
    )
  }

  MmsTheme(themeMode = settings.themeMode, accentStyle = settings.accentStyle) {
    Box(modifier = Modifier.fillMaxSize()) {
      // Animated Scenic Backdrop behind all main screens
      if (!isImmersiveRoute) {
        ScenicBackgroundCanvas(
          sceneIndex = activeScenicIndex,
          animated = settings.animatedBackgroundEnabled,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background.copy(alpha = 0.44f))
        )
      }

      Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
          if (!isImmersiveRoute) {
            Column(modifier = Modifier.navigationBarsPadding()) {
              MiniPlayerBar(
                playbackState = playbackState,
                storyVoiceState = storyVoiceState,
                onOpenMusicPlayer = { navigateTo(MmsRoute.NOW_PLAYING) },
                onOpenVisualizer = { navigateTo(MmsRoute.VISUALIZER) },
                onToggleMusicPlayPause = { vm.playerManager.togglePlayPause() },
                onNextTrack = { vm.playerManager.next() },
                onToggleStoryVoice = { StoryVoiceEngine.togglePlayPause() },
                onStopStoryVoice = { StoryVoiceEngine.stop() },
              )
              NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
              ) {
                val navItems = listOf(
                  MmsRoute.HOME to Icons.Rounded.Home,
                  MmsRoute.OFFLINE_MUSIC to Icons.Rounded.LibraryMusic,
                  MmsRoute.VISUALIZER to Icons.Rounded.GraphicEq,
                  MmsRoute.MOVIES to Icons.Rounded.Movie,
                  MmsRoute.EBOOKS to Icons.Rounded.AutoStories,
                )
                navItems.forEach { (dest, icon) ->
                  NavigationBarItem(
                    selected = currentRoute == dest.name,
                    onClick = { navigateTo(dest) },
                    icon = { Icon(icon, contentDescription = dest.label) },
                    label = { Text(dest.label.substringBefore(" "), maxLines = 1) },
                  )
                }
              }
            }
          }
        },
      ) { innerPadding ->
        val contentMod =
          if (isImmersiveRoute) Modifier.fillMaxSize()
          else Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = innerPadding.calculateBottomPadding() * 0f)

        NavHost(
          navController = navController,
          startDestination = MmsRoute.HOME.name,
          modifier = contentMod,
        ) {
          composable(MmsRoute.HOME.name) {
            HomeScreen(
              settings = settings,
              activeScenicIndex = activeScenicIndex,
              effectiveHour = effectiveHour,
              isDay = locationIsDay,
              recentlyPlayed = recentlyPlayed,
              aiSuggestedTracks = aiSuggestedTracks,
              trendingMusic = onlineMusicResults.ifEmpty { cachedOnlineSongs },
              offlineTracks = offlineTracks,
              recentlyReadBooks = recentlyReadBooks,
              recommendedBooks = onlineBooksResults,
              audiobooks = audiobookResults,
              unifiedSearch = unifiedSearch,
              onNavigate = { navigateTo(it) },
              onPlayTracks = { list, idx ->
                vm.playTrackList(list, idx)
                navigateTo(MmsRoute.NOW_PLAYING)
              },
              onPlayAiMix = { idx ->
                vm.playAiSuggestedMix(idx)
                navigateTo(MmsRoute.NOW_PLAYING)
              },
              onSelectShuffleMode = { mode -> vm.setShuffleMode(mode) },
              onUnifiedSearch = { q -> vm.searchAllOnline(q) },
              onClearUnifiedSearch = { vm.clearUnifiedSearch() },
              onPlayMovie = { vid ->
                pendingMovieToPlay = vid
                navigateTo(MmsRoute.MOVIES)
              },
              onPlayAudiobook = { ab ->
                vm.playAudiobook(ab)
                navigateTo(MmsRoute.NOW_PLAYING)
              },
              onOpenBook = { book ->
                vm.openOrDownloadBook(book) {
                  navController.navigate(ROUTE_READER)
                }
              },
              onCycleWeather = { cycleWeatherMode() },
              onSyncLocationWeather = { requestLiveLocationSync() },
              onSelectScenic = { idx ->
                vm.updateSettings { it.copy(autoScenicByTimeWeather = false, scenicBackgroundIndex = idx) }
              },
              onPlayJson = { json, forceHandsFree ->
                vm.playFromJson(json, forceHandsFree) { navigateTo(MmsRoute.HANDS_FREE) }
              },
              onOpenJuno = { showJunoSheet = true },
              onSearchOnlineMusic = { query ->
                vm.loadOnlineMusic("YouTube Music", query)
                navigateTo(MmsRoute.ONLINE_MUSIC)
              },
            )
          }

          composable(MmsRoute.NOW_PLAYING.name) {
            MusicPlayerScreen(
              playbackState = playbackState,
              fftSnapshot = fftSnapshot,
              playlists = playlists,
              aiSuggestedTracks = aiSuggestedTracks,
              onBack = { navController.popBackStack() },
              onTogglePlayPause = { vm.playerManager.togglePlayPause() },
              onNext = { vm.playerManager.next() },
              onPrevious = { vm.playerManager.previous() },
              onSeekTo = { vm.playerManager.seekTo(it) },
              onToggleShuffle = { vm.playerManager.toggleShuffle() },
              onSelectShuffleMode = { mode -> vm.setShuffleMode(mode) },
              onCycleRepeat = { vm.playerManager.cycleRepeatMode() },
              onToggleFavorite = { vm.toggleFavorite(it) },
              onPlayQueueIndex = { idx -> vm.playTrackList(playbackState.queue, idx) },
              onPlaySuggestedTrack = { list, idx -> vm.playTrackList(list, idx) },
              onAddTrackToPlaylist = { pid, pname, t -> vm.addTrackToPlaylist(pid, pname, t) },
              onCreatePlaylistAndAdd = { name, t -> vm.createPlaylistAndAdd(name, t) },
              onOpenVisualizer = { navigateTo(MmsRoute.VISUALIZER) },
              onOpenEqualizer = { navigateTo(MmsRoute.EQUALIZER) },
              onOpenHandsFree = { navigateTo(MmsRoute.HANDS_FREE) },
              onPlayJson = { json, forceHandsFree ->
                vm.playFromJson(json, forceHandsFree) { navigateTo(MmsRoute.HANDS_FREE) }
              },
              modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )
          }

          composable(MmsRoute.VISUALIZER.name) {
            VisualizerScreen(
              fftSnapshot = fftSnapshot,
              playbackState = playbackState,
              settings = settings,
              effectiveHour = effectiveHour,
              isDay = locationIsDay,
              activeScenicIndex = activeScenicIndex,
              onBack = { navController.popBackStack() },
              onTogglePlayPause = { vm.playerManager.togglePlayPause() },
              onSelectScene = { idx -> vm.updateSettings { it.copy(visualizerSceneIndex = idx) } },
              onApplyPreset = { vm.applyVisualizerPreset(it) },
              onUpdateSettings = { vm.updateSettings(it) },
              onCycleWeather = { cycleWeatherMode() },
              onOpenHandsFree = { navigateTo(MmsRoute.HANDS_FREE) },
            )
          }

          composable(MmsRoute.HANDS_FREE.name) {
            HandsFreeLockScreen(
              playbackState = playbackState,
              fftSnapshot = fftSnapshot,
              settings = settings,
              activeScenicIndex = activeScenicIndex,
              isTouchLocked = handsFreeTouchLocked,
              autoAnnounce = handsFreeAutoAnnounce,
              isWakeActive = junoState.backgroundWakeEnabled,
              onToggleWakeMic = {
                if (junoState.backgroundWakeEnabled) {
                  showJunoSheet = true
                } else {
                  enableHandsFreeAndMic(openHandsFreeScreen = false)
                }
              },
              onSetTouchLocked = { vm.setHandsFreeTouchLocked(it) },
              onSetAutoAnnounce = { vm.setHandsFreeAutoAnnounce(it) },
              onBack = { navController.popBackStack() },
              onTogglePlayPause = { vm.playerManager.togglePlayPause() },
              onNext = { vm.playerManager.next() },
              onPrevious = { vm.playerManager.previous() },
              onCycleWeather = { cycleWeatherMode() },
              onNextVisualizer = {
                vm.updateSettings { it.copy(visualizerSceneIndex = (it.visualizerSceneIndex + 1) % 15) }
              },
              onPlayJson = { json, forceHandsFree ->
                vm.playFromJson(json, forceHandsFree) { navigateTo(MmsRoute.HANDS_FREE) }
              },
              onOpenJuno = { showJunoSheet = true },
              modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )
          }

          composable(MmsRoute.EQUALIZER.name) {
            EqualizerScreen(
              eqState = eqState,
              settings = settings,
              fftSnapshot = fftSnapshot,
              onBack = { navController.popBackStack() },
              onSaveCustomPreset = { vm.saveCustomEqPreset() },
              onSelectSpatialMode = { vm.applySpatialMode(it) },
              onUpdateSettings = { vm.updateSettings(it) },
            )
          }

          composable(MmsRoute.ONLINE_MUSIC.name) {
            OnlineMusicScreen(
              selectedCategory = onlineMusicCategory,
              selectedLanguage = onlineMusicLanguage,
              initialSearchQuery = onlineMusicSearchQuery,
              tracks = onlineMusicResults,
              playlists = playlists,
              aiSuggestedTracks = aiSuggestedTracks,
              shuffleMode = playbackState.shuffleMode,
              isFromCache = isOnlineMusicFromCache,
              recentSearches = recentMusicSearches,
              isLoading = isLoadingOnlineMusic,
              errorMessage = onlineMusicError,
              onBack = { navController.popBackStack() },
              onSelectCategory = { cat, search, lang -> vm.loadOnlineMusic(cat, search, lang) },
              onPlayTracks = { list, idx ->
                vm.playTrackList(list, idx)
                navigateTo(MmsRoute.NOW_PLAYING)
              },
              onSelectShuffleMode = { mode -> vm.setShuffleMode(mode) },
              onAddTrackToPlaylist = { pid, pname, t -> vm.addTrackToPlaylist(pid, pname, t) },
              onCreatePlaylistAndAdd = { name, t -> vm.createPlaylistAndAdd(name, t) },
              onPlayJson = { json, forceHandsFree ->
                vm.playFromJson(json, forceHandsFree) { navigateTo(MmsRoute.HANDS_FREE) }
              },
            )
          }

          composable(MmsRoute.OFFLINE_MUSIC.name) {
            OfflineMusicScreen(
              offlineTracks = offlineTracks,
              favoriteTracks = favoriteTracks,
              recentlyPlayed = recentlyPlayed,
              playlists = playlists,
              onBack = { navController.popBackStack() },
              onScanFolder = { vm.scanAudioFolderTree(it) },
              onImportAudioFiles = { vm.importAudioFiles(it) },
              onPlayTracks = { list, idx ->
                vm.playTrackList(list, idx)
                navigateTo(MmsRoute.NOW_PLAYING)
              },
              onToggleFavorite = { vm.toggleFavorite(it) },
            )
          }

          composable(MmsRoute.MOVIES.name) {
            MoviesScreen(
              offlineVideos = offlineVideos,
              onlineVideos = onlineVideos,
              isLoadingOnline = isLoadingOnlineVideos,
              initialVideoToPlay = pendingMovieToPlay,
              onConsumeInitialVideo = { pendingMovieToPlay = null },
              onScanVideoFolder = { vm.scanVideoFolderTree(it) },
              onImportVideoFiles = { vm.importVideoFiles(it) },
              onSearchOnlineMovies = { q -> vm.loadOnlineMovies(q) },
              onPlayDirectUrl = { title, url, onReady -> vm.playDirectVideoUrl(title, url, onReady) },
              onSaveVideoProgress = { vidId, pos -> vm.saveVideoProgress(vidId, pos) },
              onAttachVideoSubtitle = { vidId, sub -> vm.saveVideoSubtitle(vidId, sub) },
              onDeleteVideo = { vidId -> vm.deleteVideo(vidId) },
              onOpenEqualizer = { navigateTo(MmsRoute.EQUALIZER) },
              onBack = { navController.popBackStack() },
            )
          }

          composable(MmsRoute.EBOOKS.name) {
            BooksHubScreen(
              startInAudiobooks = false,
              selectedSection = bookSection,
              onlineBooks = onlineBooksResults,
              downloadedBooks = downloadedBooks,
              recentlyReadBooks = recentlyReadBooks,
              audiobooks = audiobookResults,
              downloadProgress = downloadProgress,
              isLoading = isLoadingBooks,
              errorMessage = booksError,
              onBack = { navController.popBackStack() },
              onSelectSection = { sec, q -> vm.loadBooksCatalog(sec, q) },
              onSelectAudiobookGenre = { g, q -> vm.loadAudiobooks(g, q) },
              onDownloadBook = { vm.downloadBook(it) },
              onDeleteBook = { vm.deleteDownloadedBook(it) },
              onOpenReader = { b ->
                vm.openOrDownloadBook(b) {
                  navController.navigate(ROUTE_READER)
                }
              },
              onPlayAudiobook = { ab ->
                vm.playAudiobook(ab)
                navigateTo(MmsRoute.NOW_PLAYING)
              },
              onImportLocalBook = { uri ->
                vm.importLocalBook(uri) { imported ->
                  vm.openBookInReader(imported)
                  navController.navigate(ROUTE_READER)
                }
              },
            )
          }

          composable(MmsRoute.AUDIOBOOKS.name) {
            BooksHubScreen(
              startInAudiobooks = true,
              selectedSection = bookSection,
              onlineBooks = onlineBooksResults,
              downloadedBooks = downloadedBooks,
              recentlyReadBooks = recentlyReadBooks,
              audiobooks = audiobookResults,
              downloadProgress = downloadProgress,
              isLoading = isLoadingBooks,
              errorMessage = booksError,
              onBack = { navController.popBackStack() },
              onSelectSection = { sec, q -> vm.loadBooksCatalog(sec, q) },
              onSelectAudiobookGenre = { g, q -> vm.loadAudiobooks(g, q) },
              onDownloadBook = { vm.downloadBook(it) },
              onDeleteBook = { vm.deleteDownloadedBook(it) },
              onOpenReader = { b ->
                vm.openOrDownloadBook(b) {
                  navController.navigate(ROUTE_READER)
                }
              },
              onPlayAudiobook = { ab ->
                vm.playAudiobook(ab)
                navigateTo(MmsRoute.NOW_PLAYING)
              },
              onImportLocalBook = { uri ->
                vm.importLocalBook(uri) { imported ->
                  vm.openBookInReader(imported)
                  navController.navigate(ROUTE_READER)
                }
              },
            )
          }

          composable(ROUTE_READER) {
            val book = activeReaderBook
            if (book == null) {
              LaunchedEffect(Unit) { navController.popBackStack() }
            } else {
              val annotations by vm.observeAnnotations(book.id).collectAsStateWithLifecycle(emptyList())
              ReaderScreen(
                book = book,
                settings = settings,
                storyVoiceState = storyVoiceState,
                annotations = annotations,
                onBack = { navController.popBackStack() },
                onSaveProgress = { page, chap, total ->
                  vm.saveReaderProgress(book.id, page, chap, total)
                },
                onAddBookmark = { ch, pg, snip -> vm.addBookmark(book.id, ch, pg, snip) },
                onAddHighlight = { ch, pg, snip -> vm.addHighlight(book.id, ch, pg, snip) },
                onRetryDownload = { target -> vm.downloadBook(target) },
                onUpdateSettings = { vm.updateSettings(it) },
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
              )
            }
          }

          composable(MmsRoute.SETTINGS.name) {
            val storageMb = remember { vm.repository.calculateDownloadedStorageMb() }
            SettingsScreen(
              settings = settings,
              storageUsedMb = storageMb,
              onBack = { navController.popBackStack() },
              onUpdateSettings = { vm.updateSettings(it) },
              onSyncLocationWeather = { requestLiveLocationSync() },
              onScanFolder = { vm.scanAudioFolderTree(it) },
              onOpenEqualizer = { navigateTo(MmsRoute.EQUALIZER) },
              onToggleHandsFreeWake = { enable ->
                if (enable) {
                  enableHandsFreeAndMic(openHandsFreeScreen = false)
                } else {
                  JunoCoordinator.enableBackgroundWake(false)
                  vm.updateSettings { it.copy(handsFreeVoiceWakePreferred = false) }
                }
              },
              onShowHandsFreeGuide = { showHandsFreeGuideManual = true },
            )
          }
        }
      }

      // Floating In-App MMS Navigation Bubble (hidden during fullscreen Movies/Reader)
      if (!isImmersiveRoute) {
        MmsNavigationBubble(
          currentRoute = currentRoute,
          onNavigate = { navigateTo(it) },
          onOpenJuno = { showJunoSheet = true },
          modifier = Modifier.align(Alignment.BottomEnd),
        )
      }

      // 1st-launch Hands-Free Mode prompt + Mic activation + "How to Call Him" guide
      if ((settingsLoaded && !settings.hasCompletedHandsFreeOnboarding) || showHandsFreeGuideManual) {
        HandsFreeOnboardingDialog(
          onEnableHandsFreeAndMic = { enableHandsFreeAndMic(openHandsFreeScreen = true) },
          onSkip = {
            vm.updateSettings {
              it.copy(
                hasCompletedHandsFreeOnboarding = true,
                handsFreeVoiceWakePreferred = false,
              )
            }
            showHandsFreeGuideManual = false
          },
        )
      }

      if (showJunoSheet) {
        JunoAssistantSheet(
          junoState = junoState,
          onDismiss = { showJunoSheet = false },
          onStartListen = { JunoCoordinator.startSingleCommandListen() },
          onStopListen = { JunoCoordinator.stopAllListening() },
          onToggleBackgroundWake = { enable ->
            val ok = JunoCoordinator.enableBackgroundWake(enable)
            vm.updateSettings { it.copy(handsFreeVoiceWakePreferred = enable && ok) }
          },
          onSelectLanguage = { opt -> JunoCoordinator.setLanguageOption(opt) },
          onToggleVoiceReply = { enabled -> JunoCoordinator.setVoiceReplyEnabled(enabled) },
          onSubmitCommand = { cmd -> JunoCoordinator.submitTextCommand(cmd, triggeredByVoice = false) },
          onPermissionRefreshed = { JunoCoordinator.refreshPermissionsAndAvailability() },
        )
      }
    }
  }
}
