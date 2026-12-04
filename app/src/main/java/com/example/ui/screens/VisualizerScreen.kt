package com.example.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import com.example.audio.FftSnapshot
import com.example.data.local.MmsSettings
import com.example.data.local.VisualizerPreset
import com.example.media.PlaybackUiState
import com.example.ui.components.SCENIC_SCENES
import com.example.ui.components.ScenicBackgroundCanvas
import com.example.ui.components.ScenicGifThumbnail
import com.example.ui.components.VISUALIZER_SCENES
import com.example.ui.components.VisualizerCanvas
import com.example.ui.components.resolveAutoScenicIndex
import com.example.ui.components.resolveTimeOfDayPeriod
import kotlinx.coroutines.delay

@Composable
fun VisualizerScreen(
  fftSnapshot: FftSnapshot,
  playbackState: PlaybackUiState,
  settings: MmsSettings,
  effectiveHour: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
  isDay: Boolean? = null,
  activeScenicIndex: Int = if (settings.autoScenicByTimeWeather) resolveAutoScenicIndex(settings.weatherCondition, effectiveHour, isDay) else settings.scenicBackgroundIndex,
  onBack: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onSelectScene: (Int) -> Unit,
  onApplyPreset: (VisualizerPreset) -> Unit,
  onUpdateSettings: ((MmsSettings) -> MmsSettings) -> Unit,
  onCycleWeather: () -> Unit = {},
  onOpenHandsFree: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var isFullscreen by remember { mutableStateOf(false) }

  LaunchedEffect(settings.visualizerAutoChange) {
    if (!settings.visualizerAutoChange) return@LaunchedEffect
    while (true) {
      delay(12_000L)
      onSelectScene((settings.visualizerSceneIndex + 1) % VISUALIZER_SCENES.size)
    }
  }

  val activeScene = VISUALIZER_SCENES.getOrElse(settings.visualizerSceneIndex) { VISUALIZER_SCENES.first() }
  val activeScenicIdx = activeScenicIndex

  Box(modifier = modifier.fillMaxSize()) {
    // Backdrop GIF scene beneath visualizer
    ScenicBackgroundCanvas(
      sceneIndex = activeScenicIdx,
      animated = settings.animatedBackgroundEnabled,
      modifier = Modifier.fillMaxSize(),
    )
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF050811).copy(alpha = 0.65f)))

    if (isFullscreen) {
      VisualizerCanvas(
        snapshot = fftSnapshot,
        sceneIndex = settings.visualizerSceneIndex,
        sensitivity = settings.visualizerSensitivity,
        bassResponse = settings.visualizerBassResponse,
        motionIntensity = settings.visualizerMotionIntensity,
        artworkUri = playbackState.currentTrack?.artworkUri,
        modifier = Modifier.fillMaxSize().clickable { isFullscreen = false },
      )
      Row(
        modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = { onSelectScene((settings.visualizerSceneIndex + 14) % 15) }) {
          Icon(Icons.Rounded.SkipPrevious, contentDescription = "Prev Scene", tint = Color.White)
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp).clickable { onTogglePlayPause() }) {
          Box(contentAlignment = Alignment.Center) {
            Icon(if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play/Pause", tint = Color.White)
          }
        }
        IconButton(onClick = { onSelectScene((settings.visualizerSceneIndex + 1) % 15) }) {
          Icon(Icons.Rounded.SkipNext, contentDescription = "Next Scene", tint = Color.White)
        }
        IconButton(onClick = { isFullscreen = false }) {
          Icon(Icons.Rounded.FullscreenExit, contentDescription = "Exit Fullscreen", tint = Color.White)
        }
      }
    } else {
      Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 170.dp),
      ) {
        // Header
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
          }
          Column(modifier = Modifier.weight(1f)) {
            Text("Vizz.fm Audio Visualizer", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text(
              text = if (fftSnapshot.isPlayingAudio) "LIVE 2048-pt 120Hz FFT • ${playbackState.currentTrack?.title ?: "Active Stream"}" else "AUDIO SILENT • Play a song for live FFT",
              style = MaterialTheme.typography.labelSmall,
              color = if (fftSnapshot.isPlayingAudio) Color(0xFF10B981) else Color(0xFFF59E0B),
            )
          }
          IconButton(onClick = onOpenHandsFree, modifier = Modifier.testTag("visualizer_handsfree_btn")) {
            Icon(Icons.Rounded.Lock, contentDescription = "Hands-Free Lock Mode", tint = Color.White)
          }
          IconButton(onClick = { isFullscreen = true }, modifier = Modifier.testTag("visualizer_fullscreen")) {
            Icon(Icons.Rounded.Fullscreen, contentDescription = "Fullscreen", tint = Color.White)
          }
        }

        // Main Visualizer Viewport
        Surface(
          shape = RoundedCornerShape(24.dp),
          color = Color(0xFF050811).copy(alpha = 0.72f),
          modifier = Modifier.fillMaxWidth().height(300.dp).padding(horizontal = 16.dp),
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            VisualizerCanvas(
              snapshot = fftSnapshot,
              sceneIndex = settings.visualizerSceneIndex,
              sensitivity = settings.visualizerSensitivity,
              bassResponse = settings.visualizerBassResponse,
              motionIntensity = settings.visualizerMotionIntensity,
              artworkUri = playbackState.currentTrack?.artworkUri,
              modifier = Modifier.fillMaxSize(),
            )
            // Beat Indicator Pill
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = if (fftSnapshot.isBeat) Color(0xFFF43F5E) else Color.Black.copy(0.55f),
              modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
            ) {
              Text(
                text = if (fftSnapshot.isBeat) "BEAT IMPACT" else activeScene.name,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
              )
            }
          }
        }

        Spacer(Modifier.height(12.dp))

        // Live 5-Band Spectrum Telemetry Bars
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            BandMeter("Bass", fftSnapshot.bass, Color(0xFFF43F5E), Modifier.weight(1f))
            BandMeter("LowMid", fftSnapshot.lowMid, Color(0xFFF59E0B), Modifier.weight(1f))
            BandMeter("Mid", fftSnapshot.mid, Color(0xFF10B981), Modifier.weight(1f))
            BandMeter("HiMid", fftSnapshot.highMid, Color(0xFF06B6D4), Modifier.weight(1f))
            BandMeter("Treble", fftSnapshot.treble, Color(0xFF6366F1), Modifier.weight(1f))
          }
        }

        Spacer(Modifier.height(12.dp))

        // Prev / Next Scene + Auto Change + Play/Pause
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(onClick = { onSelectScene((settings.visualizerSceneIndex + 14) % 15) }) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Visualizer", tint = Color.White)
          }
          Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp).clickable { onTogglePlayPause() }) {
            Box(contentAlignment = Alignment.Center) {
              Icon(if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = "Play/Pause", tint = Color.White)
            }
          }
          IconButton(onClick = { onSelectScene((settings.visualizerSceneIndex + 1) % 15) }) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Next Visualizer", tint = Color.White)
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Auto", style = MaterialTheme.typography.labelMedium, color = Color.White)
            Spacer(Modifier.width(6.dp))
            Switch(
              checked = settings.visualizerAutoChange,
              onCheckedChange = { v -> onUpdateSettings { it.copy(visualizerAutoChange = v) } },
            )
          }
        }

        // 15 Visualizer Scene Chips
        Text("Top 15 Visualizations", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(VISUALIZER_SCENES) { sc ->
            FilterChip(
              selected = sc.index == settings.visualizerSceneIndex,
              onClick = { onSelectScene(sc.index) },
              label = { Text(sc.name) },
            )
          }
        }

        // 5 Presets (Pulse, Flow, Prism, Surge, Dream)
        Text("Visualizer Presets", style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(VisualizerPreset.entries) { preset ->
            FilterChip(
              selected = settings.visualizerPreset == preset,
              onClick = { onApplyPreset(preset) },
              label = { Text(preset.label) },
            )
          }
        }

        // Sensitivity, Bass Response, Motion Intensity
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
          modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Engine Tuning", style = MaterialTheme.typography.titleMedium)
            Text("Sensitivity: ${String.format("%.2fx", settings.visualizerSensitivity)}", style = MaterialTheme.typography.labelSmall)
            Slider(
              value = settings.visualizerSensitivity,
              onValueChange = { v -> onUpdateSettings { it.copy(visualizerSensitivity = v) } },
              valueRange = 0.5f..2.2f,
            )
            Text("Bass Response: ${String.format("%.2fx", settings.visualizerBassResponse)}", style = MaterialTheme.typography.labelSmall)
            Slider(
              value = settings.visualizerBassResponse,
              onValueChange = { v -> onUpdateSettings { it.copy(visualizerBassResponse = v) } },
              valueRange = 0.5f..2.5f,
            )
            Text("Motion Intensity: ${String.format("%.2fx", settings.visualizerMotionIntensity)}", style = MaterialTheme.typography.labelSmall)
            Slider(
              value = settings.visualizerMotionIntensity,
              onValueChange = { v -> onUpdateSettings { it.copy(visualizerMotionIntensity = v) } },
              valueRange = 0.4f..2.2f,
            )
          }
        }

        // 15-GIF Time & Weather Backdrop Selection
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("15 Time & Weather GIFs", style = MaterialTheme.typography.titleMedium, color = Color.White)
          FilterChip(
            selected = settings.autoScenicByTimeWeather,
            onClick = onCycleWeather,
            label = { Text("${resolveTimeOfDayPeriod(effectiveHour, isDay)} • ${settings.weatherCondition}") },
          )
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(SCENIC_SCENES) { bg ->
            val selected = activeScenicIdx == bg.index
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
              modifier =
                Modifier.width(96.dp)
                  .border(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(14.dp),
                  )
                  .clickable { onUpdateSettings { it.copy(autoScenicByTimeWeather = false, scenicBackgroundIndex = bg.index) } },
            ) {
              Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ScenicGifThumbnail(
                  sceneIndex = bg.index,
                  modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                  text = "${bg.index + 1}. ${bg.name}",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color.White,
                  maxLines = 1,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun BandMeter(label: String, level: Float, color: Color, modifier: Modifier = Modifier) {
  Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    LinearProgressIndicator(
      progress = { level.coerceIn(0f, 1f) },
      color = color,
      trackColor = MaterialTheme.colorScheme.surfaceVariant,
      modifier = Modifier.fillMaxWidth().height(6.dp),
    )
    Spacer(Modifier.height(4.dp))
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}
