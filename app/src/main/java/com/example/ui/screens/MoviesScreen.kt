package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import com.example.data.local.VideoEntity

private const val MOVIES_GATEWAY_URL = "https://www.allsitehub.site/"

private class VideoBridge(
  private val onVideoPlayingChanged: (Boolean) -> Unit,
) {
  @JavascriptInterface
  fun onPlaybackState(playing: Boolean) {
    onVideoPlayingChanged(playing)
  }
}

private enum class MoviesHubTab(val label: String) {
  OFFLINE("Offline Videos"),
  ONLINE("Online Movies"),
  GATEWAY("Movie Gateway"),
}

/**
 * MX Player Pro Offline + Online Movies Hub:
 * - Tab 1: Offline Videos (zero-permission SAF video picker & folder scanner -> opens MxProVideoPlayer)
 * - Tab 2: Online Movies & Direct Stream URL (.mp4/.mkv/.m3u8 -> opens MxProVideoPlayer with AI EQ & HDR+)
 * - Tab 3: Fullscreen Movie Gateway WebView with AI CSS HDR+ picture enhancement & auto-landscape
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MoviesScreen(
  offlineVideos: List<VideoEntity>,
  onlineVideos: List<VideoEntity>,
  isLoadingOnline: Boolean,
  initialVideoToPlay: VideoEntity? = null,
  onConsumeInitialVideo: () -> Unit = {},
  onScanVideoFolder: (Uri) -> Unit,
  onImportVideoFiles: (List<Uri>) -> Unit,
  onSearchOnlineMovies: (String) -> Unit,
  onPlayDirectUrl: (String, String, (VideoEntity) -> Unit) -> Unit,
  onSaveVideoProgress: (String, Long) -> Unit,
  onAttachVideoSubtitle: (String, String?) -> Unit,
  onDeleteVideo: (String) -> Unit,
  onOpenEqualizer: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var activePlayerVideo by remember { mutableStateOf<VideoEntity?>(null) }
  var selectedTab by remember { mutableStateOf(MoviesHubTab.OFFLINE) }
  var searchOnlineQuery by remember { mutableStateOf("") }
  var directUrlInput by remember { mutableStateOf("") }
  var directTitleInput by remember { mutableStateOf("") }

  LaunchedEffect(initialVideoToPlay) {
    if (initialVideoToPlay != null) {
      activePlayerVideo = initialVideoToPlay
      selectedTab = if (initialVideoToPlay.isOnline) MoviesHubTab.ONLINE else MoviesHubTab.OFFLINE
      onConsumeInitialVideo()
    }
  }

  // If native MX Pro Video Player is open, render full immersive video player
  activePlayerVideo?.let { playingVideo ->
    MxProVideoPlayer(
      video = playingVideo,
      onSaveProgress = onSaveVideoProgress,
      onAttachSubtitle = onAttachVideoSubtitle,
      onOpenEqualizer = onOpenEqualizer,
      onBack = { activePlayerVideo = null },
      modifier = modifier,
    )
    return
  }

  val videoFilesPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      if (uris.isNotEmpty()) onImportVideoFiles(uris)
    }

  val videoFolderPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) onScanVideoFolder(uri)
    }

  if (selectedTab == MoviesHubTab.GATEWAY) {
    MovieGatewayWebView(
      onSwitchToHub = { selectedTab = MoviesHubTab.OFFLINE },
      onBack = onBack,
      modifier = modifier,
    )
    return
  }

  BackHandler { onBack() }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("MX Pro Video Studio", style = MaterialTheme.typography.titleLarge)
        Text(
          "AI HDR+ Video • 200% Volume Boost • 360°/Mono AI Audio",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.secondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(onClick = onOpenEqualizer) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI EQ & Audio Routing")
      }
    }

    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      modifier = Modifier.testTag("movies_hub_tabs"),
    ) {
      items(MoviesHubTab.entries) { tab ->
        FilterChip(
          selected = selectedTab == tab,
          onClick = { selectedTab = tab },
          label = { Text(tab.label) },
        )
      }
    }

    Spacer(Modifier.height(10.dp))

    when (selectedTab) {
      MoviesHubTab.OFFLINE -> {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = { videoFolderPicker.launch(null) },
            modifier = Modifier.weight(1f).testTag("scan_video_folder_btn"),
          ) {
            Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Scan Folder", maxLines = 1)
          }
          OutlinedButton(
            onClick = { videoFilesPicker.launch(arrayOf("video/*")) },
            modifier = Modifier.weight(1f).testTag("pick_video_files_btn"),
          ) {
            Icon(Icons.Rounded.VideoLibrary, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Pick Videos", maxLines = 1)
          }
        }

        Spacer(Modifier.height(10.dp))

        if (offlineVideos.isEmpty()) {
          Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(52.dp), tint = MaterialTheme.colorScheme.primary)
              Text("No offline videos yet", style = MaterialTheme.typography.titleMedium)
              Text(
                "Tap Scan Folder or Pick Videos to play MKV, MP4, AVI & WebM with AI HDR+ picture boost, brightness/volume swipe gestures, subtitles & 360° surround sound.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else {
          LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            items(offlineVideos, key = { it.id }) { vid ->
              VideoCardRow(
                video = vid,
                onPlay = { activePlayerVideo = vid },
                onDelete = { onDeleteVideo(vid.id) },
              )
            }
          }
        }
      }

      MoviesHubTab.ONLINE -> {
        Column(modifier = Modifier.fillMaxSize()) {
          // Direct Stream URL Box (MP4 / M3U8 / MKV / WebM)
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Text("Play Direct Online Video Stream", style = MaterialTheme.typography.labelLarge)
              OutlinedTextField(
                value = directUrlInput,
                onValueChange = { directUrlInput = it },
                placeholder = { Text("https://... (.mp4, .m3u8, .mkv, .webm)") },
                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("direct_video_url_input"),
              )
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                OutlinedTextField(
                  value = directTitleInput,
                  onValueChange = { directTitleInput = it },
                  placeholder = { Text("Optional title") },
                  singleLine = true,
                  modifier = Modifier.weight(1f),
                )
                Button(
                  enabled = directUrlInput.isNotBlank(),
                  onClick = {
                    onPlayDirectUrl(directTitleInput, directUrlInput) { created ->
                      activePlayerVideo = created
                    }
                  },
                ) {
                  Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                  Spacer(Modifier.width(4.dp))
                  Text("Play")
                }
              }
            }
          }

          Spacer(Modifier.height(10.dp))

          // Online Cinema Search
          OutlinedTextField(
            value = searchOnlineQuery,
            onValueChange = { searchOnlineQuery = it },
            placeholder = { Text("Search Archive.org open-access movies...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
              TextButton(onClick = { onSearchOnlineMovies(searchOnlineQuery) }) { Text("Search") }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          )

          Spacer(Modifier.height(10.dp))

          if (isLoadingOnline && onlineVideos.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              CircularProgressIndicator()
            }
          } else {
            LazyColumn(
              contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              items(onlineVideos, key = { it.id }) { vid ->
                VideoCardRow(
                  video = vid,
                  onPlay = { activePlayerVideo = vid },
                  onDelete = null,
                )
              }
            }
          }
        }
      }

      MoviesHubTab.GATEWAY -> Unit
    }
  }
}

@Composable
private fun VideoCardRow(
  video: VideoEntity,
  onPlay: () -> Unit,
  onDelete: (() -> Unit)?,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
    modifier = Modifier.fillMaxWidth().clickable(onClick = onPlay),
  ) {
    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier.size(width = 88.dp, height = 56.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        if (video.artworkUri != null && video.isOnline) {
          AsyncImage(
            model = video.artworkUri,
            contentDescription = video.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(Icons.Rounded.Movie, contentDescription = null)
        }
      }
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(video.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val dur = if (video.durationMs > 0L) formatVideoTime(video.durationMs) else "Stream"
        val resumeTag = if (video.lastPositionMs > 5000L) " • Resume ${formatVideoTime(video.lastPositionMs)}" else ""
        Text(
          "${video.resolutionLabel} • $dur$resumeTag",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      if (onDelete != null) {
        IconButton(onClick = onDelete) {
          Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove Video")
        }
      }
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(40.dp).clickable(onClick = onPlay),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Video", tint = Color.White)
        }
      }
    }
  }
}

/**
 * Preserved Fullscreen Movie Gateway WebView with AI CSS Picture Enhancement & auto-landscape.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MovieGatewayWebView(
  onSwitchToHub: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activity = context as? Activity

  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var loadProgress by remember { mutableIntStateOf(0) }
  var errorText by remember { mutableStateOf<String?>(null) }
  var isVideoPlaying by remember { mutableStateOf(false) }
  var isCustomFullscreen by remember { mutableStateOf(false) }
  var aiEnhanceWebVideo by remember { mutableStateOf(true) }
  var customView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

  DisposableEffect(isVideoPlaying, isCustomFullscreen) {
    val window = activity?.window
    if (activity != null && window != null) {
      val insetsController = WindowCompat.getInsetsController(window, window.decorView)
      insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      insetsController.hide(WindowInsetsCompat.Type.systemBars())

      activity.requestedOrientation =
        if (isVideoPlaying || isCustomFullscreen) {
          ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
          ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    onDispose { }
  }

  DisposableEffect(Unit) {
    onDispose {
      val window = activity?.window
      if (activity != null && window != null) {
        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      }
      webViewRef?.destroy()
    }
  }

  BackHandler {
    val wv = webViewRef
    if (isCustomFullscreen) {
      customViewCallback?.onCustomViewHidden()
      isCustomFullscreen = false
      customView = null
    } else if (wv != null && wv.canGoBack()) {
      wv.goBack()
    } else {
      onSwitchToHub()
    }
  }

  Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
    AndroidView(
      factory = { ctx ->
        WebView(ctx).apply {
          layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
          }

          addJavascriptInterface(
            VideoBridge { playing -> post { isVideoPlaying = playing } },
            "MmsMovieBridge",
          )

          webViewClient =
            object : WebViewClient() {
              override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                errorText = null
                view?.evaluateJavascript(
                  """
                  (function(){
                    if (window.__mmsHooked) return;
                    window.__mmsHooked = true;
                    function bindVideos(){
                      var vids = document.querySelectorAll('video');
                      vids.forEach(function(v){
                        if (v.__mmsBound) return;
                        v.__mmsBound = true;
                        v.style.filter = ${if (aiEnhanceWebVideo) "'contrast(1.12) saturate(1.24) brightness(1.04)'" else "'none'"};
                        v.addEventListener('play', function(){ MmsMovieBridge.onPlaybackState(true); });
                        v.addEventListener('playing', function(){ MmsMovieBridge.onPlaybackState(true); });
                        v.addEventListener('pause', function(){ MmsMovieBridge.onPlaybackState(false); });
                        v.addEventListener('ended', function(){ MmsMovieBridge.onPlaybackState(false); });
                      });
                    }
                    bindVideos();
                    new MutationObserver(bindVideos).observe(document.body || document.documentElement, {childList:true, subtree:true});
                    document.addEventListener('fullscreenchange', function(){
                      MmsMovieBridge.onPlaybackState(!!document.fullscreenElement);
                    });
                  })();
                  """.trimIndent(),
                  null,
                )
              }

              override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
              ) {
                if (request?.isForMainFrame == true) {
                  errorText = error?.description?.toString() ?: "Unable to connect to movie stream"
                }
              }
            }

          webChromeClient =
            object : WebChromeClient() {
              override fun onProgressChanged(view: WebView?, newProgress: Int) {
                loadProgress = newProgress
              }

              override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                customView = view
                customViewCallback = callback
                isCustomFullscreen = true
              }

              override fun onHideCustomView() {
                customView = null
                customViewCallback = null
                isCustomFullscreen = false
              }
            }

          loadUrl(MOVIES_GATEWAY_URL)
          webViewRef = this
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

    if (isCustomFullscreen && customView != null) {
      AndroidView(
        factory = { ctx ->
          FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(customView)
          }
        },
        modifier = Modifier.fillMaxSize().background(Color.Black),
      )
    }

    if (loadProgress in 1..99) {
      LinearProgressIndicator(
        progress = { loadProgress / 100f },
        modifier = Modifier.align(Alignment.TopCenter),
      )
    }

    Surface(
      shape = RoundedCornerShape(20.dp),
      color = Color.Black.copy(alpha = 0.65f),
      modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = {
          aiEnhanceWebVideo = !aiEnhanceWebVideo
          val filterCss = if (aiEnhanceWebVideo) "contrast(1.12) saturate(1.24) brightness(1.04)" else "none"
          webViewRef?.evaluateJavascript(
            "document.querySelectorAll('video').forEach(function(v){ v.style.filter='$filterCss'; });",
            null,
          )
        }) {
          Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = "Toggle AI Picture HDR+",
            tint = if (aiEnhanceWebVideo) MaterialTheme.colorScheme.secondary else Color.White,
          )
        }
        IconButton(onClick = { webViewRef?.let { if (it.canGoBack()) it.goBack() else onSwitchToHub() } }) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        IconButton(onClick = { webViewRef?.let { if (it.canGoForward()) it.goForward() } }) {
          Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Forward", tint = Color.White)
        }
        IconButton(onClick = { webViewRef?.reload() }) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = Color.White)
        }
        IconButton(onClick = { isVideoPlaying = !isVideoPlaying }) {
          Icon(
            Icons.Rounded.ScreenRotation,
            contentDescription = "Toggle Landscape",
            tint = if (isVideoPlaying || isCustomFullscreen) MaterialTheme.colorScheme.secondary else Color.White,
          )
        }
        IconButton(onClick = onBack) {
          Icon(Icons.Rounded.Close, contentDescription = "Exit Movies", tint = Color.White)
        }
      }
    }

    errorText?.let { err ->
      Box(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14).copy(alpha = 0.94f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(24.dp)) {
          Text("Movie Gateway Offline", style = MaterialTheme.typography.titleLarge, color = Color.White)
          Text(err, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
          Spacer(Modifier.height(6.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
              errorText = null
              webViewRef?.loadUrl(MOVIES_GATEWAY_URL)
            }) { Text("Retry") }
            Button(onClick = onSwitchToHub) { Text("Offline Videos") }
          }
        }
      }
    }
  }
}
