package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import com.example.data.local.AccentStyle
import com.example.data.local.MmsSettings
import com.example.data.local.ReaderTheme
import com.example.data.local.ThemeMode
import com.example.ui.components.SCENIC_SCENES
import com.example.ui.components.ScenicGifThumbnail

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
  settings: MmsSettings,
  storageUsedMb: Double,
  onBack: () -> Unit,
  onUpdateSettings: ((MmsSettings) -> MmsSettings) -> Unit,
  onSyncLocationWeather: () -> Unit = {},
  onScanFolder: (Uri) -> Unit,
  onOpenEqualizer: () -> Unit,
  onToggleHandsFreeWake: (Boolean) -> Unit = {},
  onShowHandsFreeGuide: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val folderPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) onScanFolder(uri)
    }

  val formattedStorage = remember(storageUsedMb) { String.format("%.2f MB", storageUsedMb) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 175.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Text("Settings", style = MaterialTheme.typography.titleLarge)
      }
    }

    // Appearance
    item {
      SettingsCard("Appearance & Scenic Engine") {
        Text("Theme Mode", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ThemeMode.entries.forEach { mode ->
            FilterChip(
              selected = settings.themeMode == mode,
              onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
              label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
            )
          }
        }

        Text("Accent Color", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          AccentStyle.entries.forEach { acc ->
            FilterChip(
              selected = settings.accentStyle == acc,
              onClick = { onUpdateSettings { it.copy(accentStyle = acc) } },
              label = { Text(acc.label) },
            )
          }
        }

        SettingsToggleRow("Animated 15-GIF Scenic Engine", settings.animatedBackgroundEnabled) { v ->
          onUpdateSettings { it.copy(animatedBackgroundEnabled = v) }
        }
        SettingsToggleRow("Auto GIF by Time & Weather", settings.autoScenicByTimeWeather) { v ->
          onUpdateSettings { it.copy(autoScenicByTimeWeather = v) }
        }
        SettingsToggleRow("Live Weather & Time by Location", settings.liveLocationWeatherEnabled) { v ->
          onUpdateSettings { it.copy(liveLocationWeatherEnabled = v, autoScenicByTimeWeather = true) }
          if (v) onSyncLocationWeather()
        }
        Button(onClick = onSyncLocationWeather, modifier = Modifier.fillMaxWidth()) {
          val locText = settings.locationCityLabel.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
          Text("Sync Weather & Time Now$locText")
        }

        Text("Weather Mode (${settings.weatherCondition})", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          listOf("Clear", "Hot", "Cold", "Rainy", "Storm", "Snow", "Cloudy", "Windy").forEach { w ->
            FilterChip(
              selected = settings.weatherCondition.equals(w, true),
              onClick = { onUpdateSettings { it.copy(autoScenicByTimeWeather = true, weatherCondition = w) } },
              label = { Text(w) },
            )
          }
        }

        Text("15 Scenic GIFs (${SCENIC_SCENES.getOrNull(settings.scenicBackgroundIndex)?.name ?: ""})", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          SCENIC_SCENES.forEach { sc ->
            FilterChip(
              selected = !settings.autoScenicByTimeWeather && settings.scenicBackgroundIndex == sc.index,
              onClick = { onUpdateSettings { it.copy(autoScenicByTimeWeather = false, scenicBackgroundIndex = sc.index) } },
              leadingIcon = {
                ScenicGifThumbnail(
                  sceneIndex = sc.index,
                  modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)),
                )
              },
              label = { Text("${sc.index + 1}. ${sc.name}") },
            )
          }
        }
      }
    }

    // Audio
    item {
      SettingsCard("Audio & Visualizer") {
        Button(onClick = onOpenEqualizer, modifier = Modifier.fillMaxWidth()) {
          Text("Open Equalizer & Dolby Atmos FX")
        }
        SettingsToggleRow(
          "Notification Shade Live Visualizer (No Album Art)",
          settings.notificationVisualizerEnabled,
        ) { v ->
          onUpdateSettings { it.copy(notificationVisualizerEnabled = v) }
        }
        Text("Visualizer Sensitivity: ${String.format("%.2fx", settings.visualizerSensitivity)}", style = MaterialTheme.typography.labelSmall)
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
      }
    }

    // Library
    item {
      SettingsCard("Library & Storage") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          Column(modifier = Modifier.weight(1f)) {
            Text("Offline Books & TTS Cache", style = MaterialTheme.typography.titleMedium)
            Text("Used: $formattedStorage (app-private storage)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
        Button(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
          Text("Scan Music Folder (Zero-Permission SAF)")
        }
      }
    }

    // eBooks & TTS
    item {
      SettingsCard("eBooks & Story Voice TTS") {
        Text("Default Reading Theme", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          ReaderTheme.entries.forEach { t ->
            FilterChip(
              selected = settings.readerTheme == t,
              onClick = { onUpdateSettings { it.copy(readerTheme = t) } },
              label = { Text(t.label) },
            )
          }
        }
        Text("Reader Font Size: ${settings.readerFontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelSmall)
        Slider(
          value = settings.readerFontSizeSp,
          onValueChange = { v -> onUpdateSettings { it.copy(readerFontSizeSp = v) } },
          valueRange = 13f..28f,
        )
        Text("Story Voice Speed: ${String.format("%.2fx", settings.ttsSpeechRate)}", style = MaterialTheme.typography.labelSmall)
        Slider(
          value = settings.ttsSpeechRate,
          onValueChange = { v -> onUpdateSettings { it.copy(ttsSpeechRate = v) } },
          valueRange = 0.65f..1.65f,
        )
      }
    }

    // Playback & Hands-Free Voice
    item {
      SettingsCard("Playback & Hands-Free Voice") {
        SettingsToggleRow("Always-Ready Wake Mic (\"Hey Mike\" / \"Hey Juno\")", settings.handsFreeVoiceWakePreferred) { v ->
          onToggleHandsFreeWake(v)
        }
        Button(onClick = onShowHandsFreeGuide, modifier = Modifier.fillMaxWidth()) {
          Text("How to Call Hands-Free Mode (\"Hey Mike\" / \"Hey Juno\")")
        }
        SettingsToggleRow("Background Playback Service", settings.backgroundPlayback) { v ->
          onUpdateSettings { it.copy(backgroundPlayback = v) }
        }
        SettingsToggleRow("Resume Last Song", settings.resumeLastSong) { v ->
          onUpdateSettings { it.copy(resumeLastSong = v) }
        }
        SettingsToggleRow("Resume Last Book", settings.resumeLastBook) { v ->
          onUpdateSettings { it.copy(resumeLastBook = v) }
        }
      }
    }

    // App Info
    item {
      SettingsCard("About MMS (m²s)") {
        Text("App Name: m²s (MMS Entertainment Studio)", style = MaterialTheme.typography.bodyMedium)
        Text("Version: 1.0.0 • Android 11 – 17 Ready", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Permissions: Zero broad storage permissions (uses Android SAF). Media playback & Story Voice run via standard mediaPlayback Foreground Services.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
      content()
    }
  }
}

@Composable
private fun SettingsToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    Spacer(Modifier.width(8.dp))
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}
