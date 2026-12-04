package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.audio.AiAudioRoutingMonitor
import com.example.audio.EffectiveAudioRouting
import com.example.audio.RoutingOverride
import com.example.data.local.VideoEntity
import com.example.media.SharedAudioEngine
import com.example.media.SrtSubtitleParser
import com.example.media.SubtitleCue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

enum class VideoAspectMode(val label: String) {
  FIT("Fit"),
  FILL("Crop / Fill"),
  RATIO_16_9("16:9"),
  RATIO_4_3("4:3"),
  STRETCH("Stretch"),
}

enum class AiVideoPictureMode(val label: String) {
  AI_VIVID_HDR("AI Vivid HDR+"),
  CINEMA_OLED("Cinema OLED"),
  NIGHT_BOOST("Night Clarity"),
  WARM_FILM("Warm Film"),
  ORIGINAL("Original"),
}

/**
 * MX Player Pro-grade Offline & Online Video Player built on Media3 ExoPlayer + SharedAudioEngine:
 * - Shares persistent AI Equalizer, AI Audio Output Enhancement & 360°/Mono smart routing
 * - GPU RenderEffect AI Video Picture HDR+ Enhancement
 * - Left vertical swipe = Brightness, Right vertical swipe = Volume + 200% AI Preamp Boost
 * - Horizontal swipe = Precision Scrub Seek, Double-tap = -10s / +10s, Pinch-to-Zoom & Pan
 * - .SRT / .VTT SAF Subtitle support, Speed (0.5x..2.0x), Aspect Ratio modes, Touch Lock, Auto-Landscape
 */
@OptIn(UnstableApi::class)
@Composable
fun MxProVideoPlayer(
  video: VideoEntity,
  onSaveProgress: (String, Long) -> Unit,
  onAttachSubtitle: (String, String?) -> Unit,
  onOpenEqualizer: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activity = context as? Activity
  val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
  val eqState by SharedAudioEngine.equalizerController.state.collectAsStateWithLifecycle()

  var isPlaying by remember { mutableStateOf(true) }
  var isBuffering by remember { mutableStateOf(true) }
  var durationMs by remember { mutableLongStateOf(video.durationMs.coerceAtLeast(0L)) }
  var positionMs by remember { mutableLongStateOf(video.lastPositionMs.coerceAtLeast(0L)) }
  var videoWidth by remember { mutableStateOf(16) }
  var videoHeight by remember { mutableStateOf(9) }

  var controlsVisible by remember { mutableStateOf(true) }
  var isLocked by remember { mutableStateOf(false) }
  var isLandscape by remember { mutableStateOf(true) }
  var aspectMode by remember { mutableStateOf(VideoAspectMode.FIT) }
  var pictureMode by remember { mutableStateOf(AiVideoPictureMode.AI_VIVID_HDR) }
  var playbackSpeed by remember { mutableFloatStateOf(1f) }
  var zoomScale by remember { mutableFloatStateOf(1f) }
  var panOffsetX by remember { mutableFloatStateOf(0f) }
  var panOffsetY by remember { mutableFloatStateOf(0f) }

  // Gesture HUD indicators
  var hudMessage by remember { mutableStateOf<String?>(null) }
  var hudIconType by remember { mutableStateOf("SEEK") }

  // Brightness & Volume/SuperBoost state
  val initialBrightness = remember {
    val attr = activity?.window?.attributes?.screenBrightness ?: -1f
    if (attr in 0f..1f) attr else 0.55f
  }
  var brightness by remember { mutableFloatStateOf(initialBrightness) }
  val maxSysVol = remember { (audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1) }
  var volumeBoostLevel by remember {
    val cur = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: (maxSysVol / 2)
    mutableFloatStateOf((cur.toFloat() / maxSysVol.toFloat()).coerceIn(0f, 1f))
  }

  // Subtitles
  var subtitleCues by remember { mutableStateOf<List<SubtitleCue>>(emptyList()) }
  var activeSubtitleUri by remember(video.id) { mutableStateOf(video.subtitleUri) }
  var textureViewRef by remember { mutableStateOf<TextureView?>(null) }

  val subtitlePicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activeSubtitleUri = uri.toString()
        onAttachSubtitle(video.id, uri.toString())
        hudIconType = "SUB"
        hudMessage = "Subtitle loaded"
      }
    }

  LaunchedEffect(activeSubtitleUri) {
    val uriStr = activeSubtitleUri ?: run {
      subtitleCues = emptyList()
      return@LaunchedEffect
    }
    subtitleCues =
      withContext(Dispatchers.IO) {
        runCatching {
          context.contentResolver.openInputStream(Uri.parse(uriStr))?.bufferedReader()?.use { it.readText() }
        }.getOrNull()?.let { SrtSubtitleParser.parseSubtitles(it) } ?: emptyList()
      }
  }

  // Dedicated Video ExoPlayer hooked directly into SharedAudioEngine (AI EQ + 360°/Mono + AI Enhance!)
  val exoPlayer = remember(video.id) {
    AiAudioRoutingMonitor.startMonitoring(context)
    val renderersFactory =
      object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
          ctx: Context,
          enableFloatOutput: Boolean,
          enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
          return DefaultAudioSink.Builder(ctx)
            .setEnableFloatOutput(false)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(SharedAudioEngine.pcmAnalyzer))
            .build()
        }
      }
    val httpFactory =
      DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setUserAgent("MMS-MxPro/1.0")

    ExoPlayer.Builder(context, renderersFactory)
      .setMediaSourceFactory(DefaultMediaSourceFactory(context).setDataSourceFactory(httpFactory))
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
          .setUsage(C.USAGE_MEDIA)
          .build(),
        true,
      )
      .build()
      .apply {
        setMediaItem(MediaItem.fromUri(Uri.parse(video.mediaUri)))
        if (video.lastPositionMs > 2000L) {
          seekTo(video.lastPositionMs)
        }
        prepare()
        playWhenReady = true
      }
  }

  // Player listener & lifecycle cleanup
  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
          SharedAudioEngine.pcmAnalyzer.isPlaying = playing
          if (exoPlayer.audioSessionId != C.AUDIO_SESSION_ID_UNSET && exoPlayer.audioSessionId != 0) {
            SharedAudioEngine.equalizerController.attachToSession(exoPlayer.audioSessionId)
          }
        }

        override fun onPlaybackStateChanged(state: Int) {
          isBuffering = state == Player.STATE_BUFFERING
          val dur = exoPlayer.duration
          if (dur > 0L) durationMs = dur
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
          if (videoSize.width > 0 && videoSize.height > 0) {
            videoWidth = videoSize.width
            videoHeight = videoSize.height
          }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
          if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
            SharedAudioEngine.equalizerController.attachToSession(audioSessionId)
          }
        }
      }
    exoPlayer.addListener(listener)
    onDispose {
      onSaveProgress(video.id, exoPlayer.currentPosition)
      exoPlayer.removeListener(listener)
      exoPlayer.release()
    }
  }

  // Immersive Fullscreen & Orientation handling
  DisposableEffect(isLandscape) {
    val window = activity?.window
    if (activity != null && window != null) {
      val insets = WindowCompat.getInsetsController(window, window.decorView)
      insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      insets.hide(WindowInsetsCompat.Type.systemBars())
      activity.requestedOrientation =
        if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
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
      SharedAudioEngine.equalizerController.setPreampDb(0f)
    }
  }

  // Progress polling + auto-hide controls + HUD clear
  LaunchedEffect(exoPlayer) {
    while (true) {
      positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
      val d = exoPlayer.duration
      if (d > 0L) durationMs = d
      delay(250L)
    }
  }

  LaunchedEffect(controlsVisible, isPlaying) {
    if (controlsVisible && isPlaying) {
      delay(4500L)
      controlsVisible = false
    }
  }

  LaunchedEffect(hudMessage) {
    if (hudMessage != null) {
      delay(1400L)
      hudMessage = null
    }
  }

  // Apply AI Picture ColorMatrix RenderEffect directly onto TextureView frames
  LaunchedEffect(pictureMode, textureViewRef) {
    val tv = textureViewRef ?: return@LaunchedEffect
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val effect = buildAiVideoRenderEffect(pictureMode)
      tv.setRenderEffect(effect)
    }
  }

  LaunchedEffect(playbackSpeed) {
    exoPlayer.setPlaybackSpeed(playbackSpeed)
  }

  BackHandler { onBack() }

  val activeCue = remember(subtitleCues, positionMs) {
    SrtSubtitleParser.activeCueAt(subtitleCues, positionMs)
  }

  val videoRatio =
    when (aspectMode) {
      VideoAspectMode.RATIO_16_9 -> 16f / 9f
      VideoAspectMode.RATIO_4_3 -> 4f / 3f
      else -> (videoWidth.toFloat() / videoHeight.coerceAtLeast(1).toFloat()).coerceIn(0.4f, 2.6f)
    }

  BoxWithConstraints(
    modifier =
      modifier
        .fillMaxSize()
        .background(Color.Black)
        .clipToBounds(),
  ) {
    val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
    val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
    val containerRatio = containerW / containerH

    val videoSurfaceModifier =
      when (aspectMode) {
        VideoAspectMode.STRETCH -> Modifier.fillMaxSize()
        VideoAspectMode.FILL -> {
          val fillScale = maxOf(containerRatio / videoRatio, videoRatio / containerRatio).coerceAtLeast(1f)
          Modifier
            .align(Alignment.Center)
            .aspectRatio(videoRatio)
            .graphicsLayer {
              scaleX = fillScale * zoomScale
              scaleY = fillScale * zoomScale
              translationX = panOffsetX
              translationY = panOffsetY
            }
        }
        else ->
          Modifier
            .align(Alignment.Center)
            .aspectRatio(videoRatio)
            .graphicsLayer {
              scaleX = zoomScale
              scaleY = zoomScale
              translationX = panOffsetX
              translationY = panOffsetY
            }
      }

    // Video Surface (TextureView so zoom/aspect/AI RenderEffect compose cleanly)
    AndroidView(
      factory = { ctx ->
        TextureView(ctx).apply {
          layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
          exoPlayer.setVideoTextureView(this)
          textureViewRef = this
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            setRenderEffect(buildAiVideoRenderEffect(pictureMode))
          }
        }
      },
      modifier = videoSurfaceModifier,
    )

    // Gesture Layer (Tap, Double Tap +/-10s, Pinch-to-Zoom, Swipe Left Brightness, Swipe Right Volume+Boost, Horizontal Seek)
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .pointerInput(isLocked) {
            detectTapGestures(
              onTap = {
                controlsVisible = !controlsVisible
              },
              onDoubleTap = { offset ->
                if (isLocked) return@detectTapGestures
                val cur = exoPlayer.currentPosition.coerceAtLeast(0L)
                if (offset.x < size.width * 0.45f) {
                  val target = (cur - 10_000L).coerceAtLeast(0L)
                  exoPlayer.seekTo(target)
                  positionMs = target
                  hudIconType = "REW"
                  hudMessage = "-10s"
                } else {
                  val maxDur = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                  val target = (cur + 10_000L).coerceAtMost(maxDur)
                  exoPlayer.seekTo(target)
                  positionMs = target
                  hudIconType = "FF"
                  hudMessage = "+10s"
                }
              },
            )
          }
          .pointerInput(isLocked) {
            if (isLocked) return@pointerInput
            detectTransformGestures { _, pan, zoom, _ ->
              if (zoom != 1f || zoomScale > 1.02f) {
                zoomScale = (zoomScale * zoom).coerceIn(1f, 3.2f)
                if (zoomScale <= 1.02f) {
                  zoomScale = 1f
                  panOffsetX = 0f
                  panOffsetY = 0f
                } else {
                  panOffsetX = (panOffsetX + pan.x).coerceIn(-450f, 450f)
                  panOffsetY = (panOffsetY + pan.y).coerceIn(-300f, 300f)
                  hudIconType = "ZOOM"
                  hudMessage = "Zoom ${String.format("%.1fx", zoomScale)}"
                }
              }
            }
          }
          .pointerInput(isLocked, durationMs) {
            if (isLocked) return@pointerInput
            var dragStartPos = 0L
            var accumSeekDeltaMs = 0L
            var gestureKind = ""
            detectDragGestures(
              onDragStart = { startOffset ->
                dragStartPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                accumSeekDeltaMs = 0L
                gestureKind =
                  when {
                    startOffset.x < size.width * 0.35f -> "BRIGHTNESS"
                    startOffset.x > size.width * 0.65f -> "VOLUME"
                    else -> "SEEK"
                  }
              },
              onDragEnd = {
                if (gestureKind == "SEEK" && accumSeekDeltaMs != 0L) {
                  val target = (dragStartPos + accumSeekDeltaMs).coerceIn(0L, durationMs.coerceAtLeast(dragStartPos + accumSeekDeltaMs))
                  exoPlayer.seekTo(target)
                  positionMs = target
                }
                gestureKind = ""
              },
              onDrag = { change, dragAmount ->
                if (zoomScale > 1.05f) return@detectDragGestures
                change.consume()
                val absX = abs(dragAmount.x)
                val absY = abs(dragAmount.y)
                if (gestureKind != "SEEK" && absX > absY * 1.4f && absX > 12f) {
                  gestureKind = "SEEK"
                }

                when (gestureKind) {
                  "BRIGHTNESS" -> {
                    brightness = (brightness - dragAmount.y / size.height.toFloat()).coerceIn(0.05f, 1f)
                    activity?.window?.let { win ->
                      val lp = win.attributes
                      lp.screenBrightness = brightness
                      win.attributes = lp
                    }
                    hudIconType = "BRIGHTNESS"
                    hudMessage = "Brightness ${(brightness * 100).toInt()}%"
                  }
                  "VOLUME" -> {
                    // Range 0.0 .. 2.0 (above 1.0 pushes AI preamp super-boost up to +12dB!)
                    volumeBoostLevel = (volumeBoostLevel - (dragAmount.y / size.height.toFloat()) * 1.8f).coerceIn(0f, 2f)
                    val sysLevel = ((volumeBoostLevel.coerceIn(0f, 1f)) * maxSysVol).toInt().coerceIn(0, maxSysVol)
                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, sysLevel, 0)
                    val extraDb = if (volumeBoostLevel > 1f) (volumeBoostLevel - 1f) * 12f else 0f
                    SharedAudioEngine.equalizerController.setPreampDb(extraDb)
                    hudIconType = "VOLUME"
                    val pct = (volumeBoostLevel * 100).toInt()
                    hudMessage = if (pct > 100) "Audio Boost $pct%" else "Volume $pct%"
                  }
                  "SEEK" -> {
                    accumSeekDeltaMs += ((dragAmount.x / size.width.toFloat()) * 120_000f).toLong()
                    val previewTarget = (dragStartPos + accumSeekDeltaMs).coerceAtLeast(0L)
                    val sign = if (accumSeekDeltaMs >= 0) "+" else "-"
                    hudIconType = "SEEK"
                    hudMessage = "${formatVideoTime(previewTarget)} ($sign${abs(accumSeekDeltaMs / 1000L)}s)"
                  }
                }
              },
            )
          },
    )

    if (isBuffering) {
      CircularProgressIndicator(
        color = Color.White,
        modifier = Modifier.align(Alignment.Center),
      )
    }

    // Live Synchronized Subtitle Overlay
    activeCue?.let { cue ->
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.Black.copy(alpha = 0.68f),
        modifier =
          Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = if (controlsVisible && !isLocked) 136.dp else 28.dp, start = 24.dp, end = 24.dp),
      ) {
        Text(
          text = cue.text,
          color = Color.White,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
          textAlign = TextAlign.Center,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
      }
    }

    // Center Floating Gesture Feedback HUD
    hudMessage?.let { msg ->
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.78f),
        modifier = Modifier.align(Alignment.Center),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          val icon =
            when (hudIconType) {
              "BRIGHTNESS" -> Icons.Rounded.BrightnessHigh
              "VOLUME" -> Icons.AutoMirrored.Rounded.VolumeUp
              "REW" -> Icons.Rounded.FastRewind
              "FF" -> Icons.Rounded.FastForward
              "SUB" -> Icons.Rounded.Subtitles
              else -> Icons.Rounded.PlayArrow
            }
          Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
          Text(msg, color = Color.White, style = MaterialTheme.typography.titleMedium)
        }
      }
    }

    // Lock Screen Unlock Button when screen is locked
    if (isLocked && controlsVisible) {
      Surface(
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.78f),
        modifier =
          Modifier
            .align(Alignment.CenterStart)
            .padding(20.dp)
            .clickable { isLocked = false },
      ) {
        Icon(
          Icons.Rounded.Lock,
          contentDescription = "Unlock Player Controls",
          tint = Color(0xFFFBBF24),
          modifier = Modifier.padding(14.dp),
        )
      }
    }

    // MX Pro Full Overlay Controls
    AnimatedVisibility(
      visible = controlsVisible && !isLocked,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.34f)),
      ) {
        // TOP BAR: Back + Title + AI Picture Enhancement + Routing Indicator + Subtitles + EQ + Rotate
        Column(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("mx_pro_back_btn")) {
              Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                video.title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val routeBadge =
                if (eqState.routingState.effectiveRouting == EffectiveAudioRouting.SURROUND_360) "360° AI Surround"
                else "Mono AI Mix"
              Text(
                "${video.resolutionLabel} • ${pictureMode.label} • $routeBadge • ${(playbackSpeed)}x",
                color = Color(0xFFCBD5E1),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            IconButton(onClick = { subtitlePicker.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*")) }) {
              Icon(Icons.Rounded.Subtitles, contentDescription = "Load Subtitle", tint = if (activeSubtitleUri != null) Color(0xFF38BDF8) else Color.White)
            }
            IconButton(onClick = onOpenEqualizer) {
              Icon(Icons.Rounded.SpatialAudio, contentDescription = "AI EQ & Routing", tint = Color.White)
            }
            IconButton(onClick = { isLandscape = !isLandscape }) {
              Icon(Icons.Rounded.ScreenRotation, contentDescription = "Toggle Orientation", tint = Color.White)
            }
          }

          // AI Picture Modes & Speed Quick Chips
          LazyRow(
            contentPadding = PaddingValues(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(AiVideoPictureMode.entries) { pMode ->
              FilterChip(
                selected = pictureMode == pMode,
                onClick = { pictureMode = pMode },
                leadingIcon = {
                  Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                label = { Text(pMode.label) },
              )
            }
          }
        }

        // CENTER TRANSPORT (-10s, Play/Pause, +10s)
        Row(
          modifier = Modifier.align(Alignment.Center),
          horizontalArrangement = Arrangement.spacedBy(28.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.62f),
            modifier = Modifier.size(56.dp).clickable {
              val t = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
              exoPlayer.seekTo(t)
              positionMs = t
            },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.FastRewind, contentDescription = "Rewind 10s", tint = Color.White, modifier = Modifier.size(28.dp))
            }
          }
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(72.dp).testTag("mx_pro_play_pause").clickable {
              if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
            },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = Color.White,
                modifier = Modifier.size(38.dp),
              )
            }
          }
          Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.62f),
            modifier = Modifier.size(56.dp).clickable {
              val maxD = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
              val t = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxD)
              exoPlayer.seekTo(t)
              positionMs = t
            },
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.FastForward, contentDescription = "Forward 10s", tint = Color.White, modifier = Modifier.size(28.dp))
            }
          }
        }

        // BOTTOM SCRUBBER & PRO ACTIONS (Lock, Speed, Aspect, 360/Mono Toggle)
        Column(
          modifier =
            Modifier
              .align(Alignment.BottomCenter)
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(formatVideoTime(positionMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
            Slider(
              value = positionMs.toFloat(),
              onValueChange = { valMs ->
                positionMs = valMs.toLong()
                exoPlayer.seekTo(positionMs)
              },
              valueRange = 0f..(durationMs.coerceAtLeast(1000L).toFloat()),
              colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary),
              modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            )
            Text(formatVideoTime(durationMs), color = Color.White, style = MaterialTheme.typography.labelMedium)
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
              IconButton(onClick = { isLocked = true }) {
                Icon(Icons.Rounded.LockOpen, contentDescription = "Lock Screen", tint = Color.White)
              }
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.clickable {
                  val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                  val idx = (speeds.indexOf(playbackSpeed) + 1) % speeds.size
                  playbackSpeed = speeds[idx]
                },
              ) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Rounded.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text("${playbackSpeed}x", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
              }
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.White.copy(alpha = 0.14f),
                modifier = Modifier.clickable {
                  val nextIdx = (VideoAspectMode.entries.indexOf(aspectMode) + 1) % VideoAspectMode.entries.size
                  aspectMode = VideoAspectMode.entries[nextIdx]
                  zoomScale = 1f
                  panOffsetX = 0f
                  panOffsetY = 0f
                },
              ) {
                Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Rounded.AspectRatio, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(aspectMode.label, color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
              }
            }

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
              modifier = Modifier.clickable {
                val nextOverride =
                  when (eqState.routingState.overrideMode) {
                    RoutingOverride.AUTO -> RoutingOverride.FORCE_360
                    RoutingOverride.FORCE_360 -> RoutingOverride.FORCE_MONO
                    RoutingOverride.FORCE_MONO -> RoutingOverride.AUTO
                  }
                AiAudioRoutingMonitor.setOverride(nextOverride, context)
              },
            ) {
              Text(
                eqState.routingState.effectiveRouting.label,
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
        }
      }
    }
  }
}

private fun buildAiVideoRenderEffect(mode: AiVideoPictureMode): RenderEffect? {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
  if (mode == AiVideoPictureMode.ORIGINAL) return null
  val matrix = ColorMatrix()
  when (mode) {
    AiVideoPictureMode.AI_VIVID_HDR -> {
      matrix.setSaturation(1.26f)
      val contrast = ColorMatrix(
        floatArrayOf(
          1.12f, 0f, 0f, 0f, -10f,
          0f, 1.12f, 0f, 0f, -10f,
          0f, 0f, 1.12f, 0f, -10f,
          0f, 0f, 0f, 1f, 0f,
        )
      )
      matrix.postConcat(contrast)
    }
    AiVideoPictureMode.CINEMA_OLED -> {
      matrix.setSaturation(1.10f)
      val deep = ColorMatrix(
        floatArrayOf(
          1.18f, 0f, 0f, 0f, -18f,
          0f, 1.16f, 0f, 0f, -18f,
          0f, 0f, 1.14f, 0f, -16f,
          0f, 0f, 0f, 1f, 0f,
        )
      )
      matrix.postConcat(deep)
    }
    AiVideoPictureMode.NIGHT_BOOST -> {
      matrix.setSaturation(1.08f)
      val lift = ColorMatrix(
        floatArrayOf(
          1.06f, 0f, 0f, 0f, 22f,
          0f, 1.06f, 0f, 0f, 22f,
          0f, 0f, 1.08f, 0f, 24f,
          0f, 0f, 0f, 1f, 0f,
        )
      )
      matrix.postConcat(lift)
    }
    AiVideoPictureMode.WARM_FILM -> {
      matrix.setSaturation(1.14f)
      val warm = ColorMatrix(
        floatArrayOf(
          1.08f, 0f, 0f, 0f, 6f,
          0f, 1.02f, 0f, 0f, 2f,
          0f, 0f, 0.92f, 0f, -4f,
          0f, 0f, 0f, 1f, 0f,
        )
      )
      matrix.postConcat(warm)
    }
    AiVideoPictureMode.ORIGINAL -> Unit
  }
  return RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix))
}

internal fun formatVideoTime(ms: Long): String {
  if (ms <= 0L) return "0:00"
  val totalSec = ms / 1000L
  val hrs = totalSec / 3600L
  val mins = (totalSec % 3600L) / 60L
  val secs = totalSec % 60L
  return if (hrs > 0L) String.format("%d:%02d:%02d", hrs, mins, secs)
  else String.format("%d:%02d", mins, secs)
}
