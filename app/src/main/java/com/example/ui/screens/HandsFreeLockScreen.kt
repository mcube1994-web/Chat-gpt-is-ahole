package com.example.ui.screens

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.audio.FftSnapshot
import com.example.data.local.MmsSettings
import com.example.media.PlaybackUiState
import com.example.tts.StoryVoiceEngine
import com.example.ui.components.JsonPlayDialog
import com.example.ui.components.SCENIC_SCENES
import com.example.ui.components.ScenicBackgroundCanvas
import com.example.ui.components.VISUALIZER_SCENES
import com.example.ui.components.VisualizerCanvas
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HandsFreeLockScreen(
  playbackState: PlaybackUiState,
  fftSnapshot: FftSnapshot,
  settings: MmsSettings,
  activeScenicIndex: Int,
  isTouchLocked: Boolean = false,
  autoAnnounce: Boolean = false,
  isWakeActive: Boolean = false,
  onToggleWakeMic: () -> Unit = {},
  onSetTouchLocked: (Boolean) -> Unit = {},
  onSetAutoAnnounce: (Boolean) -> Unit = {},
  onBack: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onNext: () -> Unit,
  onPrevious: () -> Unit,
  onCycleWeather: () -> Unit,
  onNextVisualizer: () -> Unit,
  onPlayJson: (String, Boolean) -> String?,
  onOpenJuno: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activity = context as? Activity
  var showJsonDialog by remember { mutableStateOf(false) }
  var clockText by remember { mutableStateOf("") }
  var dateText by remember { mutableStateOf("") }

  // Keep screen awake & allow displaying over lock screen while Hands-Free Mode is active
  DisposableEffect(activity) {
    activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
      activity?.setShowWhenLocked(true)
    }
    onDispose {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        activity?.setShowWhenLocked(false)
      }
    }
  }

  // Prevent accidental back button exit while Lock Screen guard is active
  BackHandler(enabled = isTouchLocked) {}

  LaunchedEffect(Unit) {
    val timeFmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
    val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    while (true) {
      val now = Date()
      clockText = timeFmt.format(now)
      dateText = dateFmt.format(now)
      delay(15_000L)
    }
  }

  val track = playbackState.currentTrack
  val sceneMeta = SCENIC_SCENES.getOrElse(activeScenicIndex) { SCENIC_SCENES.first() }
  val visMeta = VISUALIZER_SCENES.getOrElse(settings.visualizerSceneIndex) { VISUALIZER_SCENES.first() }

  // Hands-free Voice Announce whenever a new song starts while autoAnnounce is enabled
  LaunchedEffect(track?.id, autoAnnounce) {
    if (autoAnnounce && track != null) {
      StoryVoiceEngine.init(context)
      StoryVoiceEngine.loadChapterAndSpeak(
        bookId = "handsfree_auto_${track.id}",
        bookTitle = "Hands-Free Announce",
        chapterTitle = track.title,
        chapterIndex = 0,
        paragraphs = listOf("Now playing ${track.title} by ${track.artist}."),
        startParagraph = 0,
        languageHint = "en",
      )
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    // 1. Live time/weather Scenic GIF backdrop
    ScenicBackgroundCanvas(
      sceneIndex = activeScenicIndex,
      animated = settings.animatedBackgroundEnabled,
      modifier = Modifier.fillMaxSize(),
    )

    // 2. Dark readability scrim
    Box(
      modifier = Modifier.fillMaxSize().background(
        Brush.verticalGradient(
          listOf(Color(0xFF040710).copy(0.65f), Color(0xFF040710).copy(0.45f), Color(0xFF040710).copy(0.86f))
        )
      )
    )

    // 3. Fullscreen Vizz.fm Audio Visualizer layer
    VisualizerCanvas(
      snapshot = fftSnapshot,
      sceneIndex = settings.visualizerSceneIndex,
      sensitivity = settings.visualizerSensitivity,
      bassResponse = settings.visualizerBassResponse,
      motionIntensity = settings.visualizerMotionIntensity,
      artworkUri = track?.artworkUri,
      modifier = Modifier.fillMaxSize(),
    )

    // 4. Foreground Lock-Screen Hands-Free HUD
    Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 22.dp),
      verticalArrangement = Arrangement.SpaceBetween,
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Top Bar (hidden/disabled when touch-locked)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (!isTouchLocked) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("handsfree_back_btn")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Exit Hands-Free", tint = Color.White)
          }
        } else {
          Spacer(Modifier.width(48.dp))
        }

        Surface(
          shape = RoundedCornerShape(20.dp),
          color = Color.Black.copy(alpha = 0.55f),
          modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(20.dp)),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              if (isTouchLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
              contentDescription = null,
              tint = if (isTouchLocked) Color(0xFFF59E0B) else Color(0xFF10B981),
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = if (isTouchLocked) "LOCK SCREEN ACTIVE" else "HANDS-FREE MODE",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = Color.White,
            )
          }
        }

        if (!isTouchLocked) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onOpenJuno, modifier = Modifier.testTag("handsfree_juno_btn")) {
              Icon(Icons.Rounded.Mic, contentDescription = "Hey Juno", tint = Color(0xFF38BDF8))
            }
            IconButton(onClick = { showJsonDialog = true }, modifier = Modifier.testTag("handsfree_json_btn")) {
              Icon(Icons.Rounded.Code, contentDescription = "JSON Play Song", tint = Color.White)
            }
          }
        } else {
          Spacer(Modifier.width(48.dp))
        }
      }

      // Clock + Weather/GIF Pill
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
          text = clockText.ifEmpty { "--:--" },
          style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
          color = Color.White,
        )
        Text(
          text = "$dateText • ${sceneMeta.name} GIF",
          style = MaterialTheme.typography.bodySmall,
          color = Color.White.copy(alpha = 0.78f),
        )
        if (!isTouchLocked) {
          Spacer(Modifier.height(8.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = false,
              onClick = onCycleWeather,
              leadingIcon = { Icon(Icons.Rounded.WbSunny, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = { Text("${settings.weatherCondition} GIF") },
            )
            FilterChip(
              selected = false,
              onClick = onNextVisualizer,
              leadingIcon = { Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = { Text(visMeta.name.substringAfter(". ")) },
            )
            FilterChip(
              selected = autoAnnounce,
              onClick = { onSetAutoAnnounce(!autoAnnounce) },
              leadingIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = { Text("Voice") },
            )
          }
          Spacer(Modifier.height(8.dp))
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (isWakeActive) Color(0xFF10B981).copy(alpha = 0.2f) else Color(0xFF06B6D4).copy(alpha = 0.18f),
            modifier =
              Modifier.border(
                1.dp,
                if (isWakeActive) Color(0xFF34D399).copy(alpha = 0.6f) else Color(0xFF38BDF8).copy(alpha = 0.55f),
                RoundedCornerShape(16.dp),
              ).clickable { onToggleWakeMic() }.testTag("handsfree_mic_guide_chip"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                Icons.Rounded.Mic,
                contentDescription = null,
                tint = if (isWakeActive) Color(0xFF34D399) else Color(0xFF38BDF8),
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text =
                  if (isWakeActive) "Mic On • Call \"Hey Mike\" or \"Hey Juno\""
                  else "Tap to Enable Mic • Call \"Hey Mike\" / \"Hey Juno\"",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
              )
            }
          }
        }
      }

      // Bottom Track + Oversized Hands-Free Controls
      Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color(0xFF060A14).copy(alpha = 0.78f),
        modifier = Modifier.fillMaxWidth().border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp)),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(18.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
              modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              if (track?.artworkUri != null) {
                AsyncImage(
                  model = track.artworkUri,
                  contentDescription = track.title,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White)
              }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = track?.title ?: "Tap JSON Play or Select a Song",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = track?.artist ?: "Vizz.fm Live Visualizer Ready",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          val dur = playbackState.durationMs.coerceAtLeast(1L)
          val pos = playbackState.positionMs.coerceIn(0L, dur)
          LinearProgressIndicator(
            progress = { (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
          )

          // Oversized Hands-Free Transport Buttons (active even in hands-free, guarded when touch-locked)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              shape = CircleShape,
              color = Color.White.copy(alpha = if (isTouchLocked) 0.05f else 0.12f),
              modifier = Modifier.size(62.dp).clickable(enabled = !isTouchLocked) { onPrevious() },
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
              }
            }

            Surface(
              shape = CircleShape,
              color = MaterialTheme.colorScheme.primary.copy(alpha = if (isTouchLocked) 0.45f else 1f),
              modifier = Modifier.size(78.dp).clickable(enabled = !isTouchLocked) { onTogglePlayPause() }.testTag("handsfree_play_pause"),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = "Play or Pause",
                  tint = Color.White,
                  modifier = Modifier.size(42.dp),
                )
              }
            }

            Surface(
              shape = CircleShape,
              color = Color.White.copy(alpha = if (isTouchLocked) 0.05f else 0.12f),
              modifier = Modifier.size(62.dp).clickable(enabled = !isTouchLocked) { onNext() },
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
              }
            }
          }

          // Hands-Free Voice Announce + Lock Toggle + JSON Play row
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (!isTouchLocked) {
              OutlinedButton(
                onClick = {
                  val msg =
                    if (track != null) "Now playing ${track.title} by ${track.artist}."
                    else "Hands-free mode ready. Use JSON Play or choose a track."
                  StoryVoiceEngine.init(context)
                  StoryVoiceEngine.loadChapterAndSpeak(
                    bookId = "handsfree_announce",
                    bookTitle = "Hands-Free Announce",
                    chapterTitle = "Now Playing",
                    chapterIndex = 0,
                    paragraphs = listOf(msg),
                    startParagraph = 0,
                    languageHint = "en",
                  )
                },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("Speak", color = Color.White)
              }

              OutlinedButton(
                onClick = { onSetTouchLocked(true) },
                modifier = Modifier.weight(1f).testTag("handsfree_lock_btn"),
              ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFFF59E0B))
                Spacer(Modifier.width(4.dp))
                Text("Lock", color = Color.White)
              }

              OutlinedButton(
                onClick = { showJsonDialog = true },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF38BDF8))
                Spacer(Modifier.width(4.dp))
                Text("JSON", color = Color.White)
              }
            } else {
              Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFFF59E0B).copy(alpha = 0.24f),
                modifier =
                  Modifier.fillMaxWidth()
                    .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(18.dp))
                    .combinedClickable(
                      onClick = { onSetTouchLocked(false) },
                      onLongClick = { onSetTouchLocked(false) },
                    )
                    .padding(vertical = 12.dp)
                    .testTag("handsfree_unlock_btn"),
              ) {
                Row(
                  horizontalArrangement = Arrangement.Center,
                  verticalAlignment = Alignment.CenterVertically,
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Icon(Icons.Rounded.LockOpen, contentDescription = "Unlock", tint = Color(0xFFFDE047), modifier = Modifier.size(18.dp))
                  Spacer(Modifier.width(8.dp))
                  Text(
                    "Screen Locked • Tap or Long-Press to Unlock",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  if (showJsonDialog) {
    JsonPlayDialog(
      currentQueue = playbackState.queue,
      onDismiss = { showJsonDialog = false },
      onPlayJson = onPlayJson,
    )
  }
}
