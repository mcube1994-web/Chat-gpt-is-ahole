package com.example.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SpatialAudio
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.EqualizerState
import com.example.audio.SpatialSoundMode
import com.example.data.local.MmsSettings
import com.example.media.SharedAudioEngine

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(
  eqState: EqualizerState,
  settings: MmsSettings,
  onBack: () -> Unit,
  onSaveCustomPreset: () -> Unit,
  onSelectSpatialMode: (SpatialSoundMode) -> Unit,
  onUpdateSettings: ((MmsSettings) -> MmsSettings) -> Unit,
  modifier: Modifier = Modifier,
) {
  val ctrl = SharedAudioEngine.equalizerController

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 170.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // Header
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Column(modifier = Modifier.weight(1f)) {
          Text("Equalizer & Dolby Atmos", style = MaterialTheme.typography.titleLarge)
          Text(
            text =
              if (eqState.isAttached) "Hardware DSP Active • ${eqState.bands.size} Real Device Bands"
              else "Start any song to bind hardware EQ session",
            style = MaterialTheme.typography.bodySmall,
            color = if (eqState.isAttached) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = eqState.isEnabled,
          onCheckedChange = { enabled ->
            ctrl.setEnabled(enabled)
            onUpdateSettings { it.copy(eqEnabled = enabled) }
          },
          modifier = Modifier.testTag("eq_master_switch"),
        )
      }
    }

    // Dolby Atmos & Special Sound Modes (IMAX, Drum & Bass, 3D Surround, Concert Hall)
    item {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SpatialAudio, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Dolby Atmos & Special Sound FX", style = MaterialTheme.typography.titleMedium)
          }
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            SpatialSoundMode.entries.forEach { mode ->
              val selected = eqState.spatialMode == mode
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier =
                  Modifier.border(
                    1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(0.3f),
                    RoundedCornerShape(14.dp),
                  ).clickable { onSelectSpatialMode(mode) },
              ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                  Text(mode.title, style = MaterialTheme.typography.labelMedium)
                  Text(mode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
            }
          }
        }
      }
    }

    // Equalizer Presets
    item {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("EQ Presets", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          items(ctrl.builtInPresets) { preset ->
            FilterChip(
              selected = eqState.selectedPreset == preset,
              onClick = {
                ctrl.applyPreset(preset, settings.eqCustomBandsCsv)
                onUpdateSettings { it.copy(eqPresetName = preset) }
              },
              label = { Text(preset) },
            )
          }
        }
      }
    }

    // Exact Device-Supported Equalizer Bands
    item {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Device Frequency Bands (${eqState.bands.size})", style = MaterialTheme.typography.titleMedium)
            Button(onClick = onSaveCustomPreset, modifier = Modifier.testTag("eq_save_custom")) {
              Icon(Icons.Rounded.Save, contentDescription = null)
              Spacer(Modifier.width(6.dp))
              Text("Save Custom")
            }
          }
          if (eqState.bands.isEmpty()) {
            Text(
              text = "Play any Online or Offline track so MMS can query the exact hardware EQ bands supported by your device audio HAL.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            eqState.bands.forEach { band ->
              val db = band.levelMb / 100f
              Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                  Text(band.label, style = MaterialTheme.typography.labelMedium)
                  Text("${if (db >= 0) "+" else ""}${String.format("%.1f", db)} dB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                  value = band.levelMb.toFloat(),
                  onValueChange = { v -> ctrl.setBandLevel(band.index, v.toInt()) },
                  valueRange = band.minMb.toFloat()..band.maxMb.toFloat(),
                )
              }
            }
          }
        }
      }
    }

    // Bass, Treble, Balance, Preamp
    item {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Tone, Balance & Preamp", style = MaterialTheme.typography.titleMedium)

          Text("Bass Boost: ${(eqState.bassStrength / 10)}%", style = MaterialTheme.typography.labelSmall)
          Slider(
            value = eqState.bassStrength.toFloat(),
            onValueChange = { v ->
              ctrl.setBassStrength(v.toInt())
              onUpdateSettings { it.copy(eqBassStrength = v.toInt()) }
            },
            valueRange = 0f..1000f,
          )

          Text("Treble Air: ${String.format("%+.0f%%", eqState.trebleBoost * 100)}", style = MaterialTheme.typography.labelSmall)
          Slider(
            value = eqState.trebleBoost,
            onValueChange = { v ->
              ctrl.setTrebleBoost(v)
              onUpdateSettings { it.copy(eqTrebleBoost = v) }
            },
            valueRange = -1f..1f,
          )

          val balLabel =
            when {
              eqState.balance < -0.05f -> "L ${(-eqState.balance * 100).toInt()}%"
              eqState.balance > 0.05f -> "R ${(eqState.balance * 100).toInt()}%"
              else -> "Center"
            }
          Text("L / R Balance: $balLabel", style = MaterialTheme.typography.labelSmall)
          Slider(
            value = eqState.balance,
            onValueChange = { v ->
              ctrl.setBalance(v)
              onUpdateSettings { it.copy(eqBalance = v) }
            },
            valueRange = -1f..1f,
          )

          Text("Preamp Gain: ${String.format("%+.1f dB", eqState.preampDb)}", style = MaterialTheme.typography.labelSmall)
          Slider(
            value = eqState.preampDb,
            onValueChange = { v ->
              ctrl.setPreampDb(v)
              onUpdateSettings { it.copy(eqPreampDb = v) }
            },
            valueRange = -12f..12f,
          )
        }
      }
    }
  }
}
