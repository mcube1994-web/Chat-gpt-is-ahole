package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.AiAudioRoutingMonitor
import com.example.audio.EffectiveAudioRouting
import com.example.audio.EqBandInfo
import com.example.audio.EqualizerState
import com.example.audio.FftSnapshot
import com.example.audio.OutputHardwareKind
import com.example.audio.RoutingOverride
import com.example.audio.SpatialSoundMode
import com.example.data.local.MmsSettings
import com.example.media.SharedAudioEngine

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(
  eqState: EqualizerState,
  settings: MmsSettings,
  fftSnapshot: FftSnapshot = FftSnapshot(),
  onBack: () -> Unit,
  onSaveCustomPreset: () -> Unit,
  onSelectSpatialMode: (SpatialSoundMode) -> Unit,
  onUpdateSettings: ((MmsSettings) -> MmsSettings) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val ctrl = SharedAudioEngine.equalizerController
  val routing = eqState.routingState
  val liveTenBands = fftSnapshot.tenBandLevels()
  val peakHold10 = remember { FloatArray(10) }
  for (i in 0 until 10) {
    val cur = liveTenBands[i]
    peakHold10[i] = if (cur > peakHold10[i]) cur else (peakHold10[i] * 0.94f).coerceAtLeast(cur)
  }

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
          Text("10-Band AI Equalizer & FX", style = MaterialTheme.typography.titleLarge)
          Text(
            text =
              if (eqState.isAttached) "10-Band In-PCM Biquad EQ + Hardware Watchdog Active"
              else "10-Band In-PCM AI EQ Ready (31Hz–16kHz • Continuous)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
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

    // AI Smart Output Routing (Headset Single vs Both -> 360°/Mono, Speakers Single vs Dual -> 360°/Mono)
    item {
      val is360 = routing.effectiveRouting == EffectiveAudioRouting.SURROUND_360
      val icon =
        when (routing.hardwareKind) {
          OutputHardwareKind.HEADSET_DUAL_STEREO,
          OutputHardwareKind.HEADSET_SINGLE_MONO -> Icons.Rounded.Headphones
          else -> Icons.Rounded.Speaker
        }

      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("eq_ai_routing_card"),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = if (is360) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text("AI Hardware Output Routing", style = MaterialTheme.typography.titleMedium)
              Text(
                routing.effectiveRouting.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (is360) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
              )
            }
          }
          Text(
            routing.reasonSummary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            RoutingOverride.entries.forEach { mode ->
              FilterChip(
                selected = routing.overrideMode == mode,
                onClick = {
                  AiAudioRoutingMonitor.setOverride(mode, context)
                  onUpdateSettings { it.copy(audioRoutingOverride = mode.name) }
                },
                label = { Text(mode.label) },
              )
            }
          }
        }
      }
    }

    // AI Audio Output Enhancer
    item {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("eq_ai_enhance_card"),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text("AI Enhance Audio Output", style = MaterialTheme.typography.titleMedium)
              Text(
                "Adaptive clarity, warm bass harmonics & non-stop limiter",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = eqState.aiEnhanceEnabled,
              onCheckedChange = { enabled ->
                ctrl.setAiEnhance(enabled, eqState.aiEnhanceStrength)
                onUpdateSettings { it.copy(aiEnhanceEnabled = enabled) }
              },
              modifier = Modifier.testTag("eq_ai_enhance_switch"),
            )
          }
          if (eqState.aiEnhanceEnabled) {
            Text(
              "AI Enhancement Strength: ${(eqState.aiEnhanceStrength * 100).toInt()}%",
              style = MaterialTheme.typography.labelSmall,
            )
            Slider(
              value = eqState.aiEnhanceStrength,
              onValueChange = { v ->
                ctrl.setAiEnhance(true, v)
                onUpdateSettings { it.copy(aiEnhanceStrength = v) }
              },
              valueRange = 0.1f..1f,
            )
          }
        }
      }
    }

    // Dolby Atmos & Special Sound Modes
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
        Text("10-Band Presets", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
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

    // Full Audio-Reactive 10-Band ISO Graphic Equalizer + Live Spectrum & Response Curve
    item {
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("eq_10_band_card"),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Audio-Reactive 10-Band EQ", style = MaterialTheme.typography.titleMedium)
              }
              Text(
                if (fftSnapshot.isPlayingAudio) "LIVE 10-Band FFT Meter • Dynamic Punch Active"
                else "31Hz • 62Hz • 125Hz • 250Hz • 500Hz • 1k • 2k • 4k • 8k • 16k",
                style = MaterialTheme.typography.labelSmall,
                color = if (fftSnapshot.isPlayingAudio) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Text("Reactive", style = MaterialTheme.typography.labelSmall)
              Switch(
                checked = eqState.audioReactiveEqEnabled,
                onCheckedChange = { enabled ->
                  ctrl.setAudioReactiveEq(enabled)
                  onUpdateSettings { it.copy(audioReactiveEqEnabled = enabled) }
                },
                modifier = Modifier.testTag("eq_audio_reactive_switch"),
              )
            }
          }

          EqCurvePreview(
            bands = eqState.bands,
            liveLevels = liveTenBands,
            peakLevels = peakHold10,
            beatIntensity = fftSnapshot.beatIntensity,
            isPlayingAudio = fftSnapshot.isPlayingAudio,
            audioReactiveEnabled = eqState.audioReactiveEqEnabled,
            minMb = eqState.minLevelMb,
            maxMb = eqState.maxLevelMb,
            primaryColor = MaterialTheme.colorScheme.primary,
            secondaryColor = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.fillMaxWidth().height(148.dp),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            eqState.bands.forEach { b ->
              Text(
                b.label.replace("Hz", ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = {
                ctrl.resetFlat()
                onUpdateSettings { it.copy(eqPresetName = "Normal") }
              },
              modifier = Modifier.weight(1f).testTag("eq_reset_flat"),
            ) {
              Icon(Icons.Rounded.RestartAlt, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text("Reset Flat")
            }
            Button(
              onClick = onSaveCustomPreset,
              modifier = Modifier.weight(1f).testTag("eq_save_custom"),
            ) {
              Icon(Icons.Rounded.Save, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text("Save Custom")
            }
          }

          eqState.bands.forEach { band ->
            val db = band.levelMb / 100f
            val liveEnergy = liveTenBands.getOrElse(band.index) { 0f }
            val bandColor = Color.hsv((185f + band.index * 16f) % 360f, 0.85f, 1f)
            Column {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(band.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(48.dp))
                LinearProgressIndicator(
                  progress = { liveEnergy.coerceIn(0f, 1f) },
                  color = bandColor,
                  trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                  modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                )
                Text(
                  "${if (db >= 0) "+" else ""}${String.format("%.1f", db)} dB",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Slider(
                value = band.levelMb.toFloat(),
                onValueChange = { v ->
                  ctrl.setBandLevel(band.index, v.toInt())
                  val csv = ctrl.serializeBandsCsv()
                  onUpdateSettings { it.copy(eqPresetName = "Custom", eqCustomBandsCsv = csv) }
                },
                valueRange = band.minMb.toFloat()..band.maxMb.toFloat(),
                modifier = Modifier.testTag("eq_band_slider_${band.index}"),
              )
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

@Composable
private fun EqCurvePreview(
  bands: List<EqBandInfo>,
  liveLevels: FloatArray,
  peakLevels: FloatArray,
  beatIntensity: Float,
  isPlayingAudio: Boolean,
  audioReactiveEnabled: Boolean,
  minMb: Int,
  maxMb: Int,
  primaryColor: Color,
  secondaryColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = Color(0xFF060913),
    modifier = modifier.border(1.dp, primaryColor.copy(alpha = 0.25f + beatIntensity * 0.35f), RoundedCornerShape(16.dp)),
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
      if (bands.isEmpty()) return@Canvas
      val midY = size.height * 0.5f
      val span = (maxMb - minMb).coerceAtLeast(1).toFloat()
      val n = bands.size
      val slotW = size.width / n.coerceAtLeast(1)

      // Subtle reactive backdrop pulse
      if (isPlayingAudio) {
        drawCircle(
          brush = Brush.radialGradient(
            listOf(primaryColor.copy(0.22f + beatIntensity * 0.24f), Color.Transparent),
            Offset(size.width * 0.5f, size.height * 0.65f),
            size.width * 0.65f,
          ),
          radius = size.width * 0.65f,
          center = Offset(size.width * 0.5f, size.height * 0.65f),
          blendMode = BlendMode.Plus,
        )
      }

      // Reference dB lines (+15 / 0 / -15 dB)
      listOf(0.12f, 0.5f, 0.88f).forEachIndexed { idx, frac ->
        drawLine(
          color = Color.White.copy(alpha = if (idx == 1) 0.24f else 0.08f),
          start = Offset(0f, size.height * frac),
          end = Offset(size.width, size.height * frac),
          strokeWidth = if (idx == 1) 1.5f else 1f,
        )
      }

      val pts = ArrayList<Offset>(n)
      for (idx in 0 until n) {
        val band = bands[idx]
        val x = if (n <= 1) size.width / 2f else (idx.toFloat() / (n - 1)) * size.width
        val liveEnergy = liveLevels.getOrElse(idx) { 0f }.coerceIn(0f, 1f)
        val peakEnergy = peakLevels.getOrElse(idx) { 0f }.coerceIn(0f, 1f)

        // Audio-reactive vertical spectrum column behind each EQ band
        val barW = (slotW * 0.42f).coerceIn(10f, 28f)
        val barX = (x - barW * 0.5f).coerceIn(0f, size.width - barW)
        val barH = liveEnergy * (size.height * 0.88f) + if (isPlayingAudio) 4f else 2f
        val barHue = Color.hsv((188f + idx * 16f) % 360f, 0.90f, 1f)

        drawRoundRect(
          color = barHue.copy(alpha = 0.20f + liveEnergy * 0.22f),
          topLeft = Offset(barX - 2f, size.height - barH - 2f),
          size = Size(barW + 4f, barH + 2f),
          cornerRadius = CornerRadius(6f, 6f),
          blendMode = BlendMode.Plus,
        )
        drawRoundRect(
          brush = Brush.verticalGradient(
            listOf(Color.White.copy(0.75f), barHue.copy(0.78f), barHue.copy(0.18f)),
            size.height - barH,
            size.height,
          ),
          topLeft = Offset(barX, size.height - barH),
          size = Size(barW, barH),
          cornerRadius = CornerRadius(4f, 4f),
          blendMode = BlendMode.Plus,
        )
        // Peak hold cap
        val peakY = (size.height - peakEnergy * (size.height * 0.88f) - 5f).coerceIn(2f, size.height - 3f)
        drawRect(
          color = Color.White.copy(alpha = if (isPlayingAudio) 0.9f else 0.25f),
          topLeft = Offset(barX, peakY),
          size = Size(barW, 2.5f),
        )

        // Interactive + reactive EQ curve node Y
        val reactiveModMb =
          if (audioReactiveEnabled && isPlayingAudio) {
            liveEnergy * 240f * (if (idx <= 2 || idx >= 7) 1f else 0.65f)
          } else 0f
        val norm = ((band.levelMb + reactiveModMb - minMb) / span).coerceIn(0.03f, 0.97f)
        val y = size.height * (1f - norm)
        pts.add(Offset(x, y))
      }

      val linePath = Path().apply {
        moveTo(pts.first().x, pts.first().y)
        for (i in 0 until pts.lastIndex) {
          val p0 = pts[i]
          val p1 = pts[i + 1]
          val cx = (p0.x + p1.x) * 0.5f
          cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
        }
      }

      val fillPath =
        Path().apply {
          addPath(linePath)
          lineTo(pts.last().x, size.height)
          lineTo(pts.first().x, size.height)
          close()
        }

      drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(listOf(primaryColor.copy(alpha = 0.24f), Color.Transparent)),
      )
      // Outer neon bloom pass
      drawPath(
        path = linePath,
        brush = Brush.horizontalGradient(listOf(primaryColor, secondaryColor)),
        style = Stroke(width = 10f + beatIntensity * 4f, cap = StrokeCap.Round),
        alpha = 0.34f,
        blendMode = BlendMode.Plus,
      )
      // Crisp electric EQ curve line
      drawPath(
        path = linePath,
        brush = Brush.horizontalGradient(listOf(Color.White.copy(0.9f), primaryColor, secondaryColor)),
        style = Stroke(width = 4f + beatIntensity * 1.5f, cap = StrokeCap.Round),
      )

      pts.forEachIndexed { idx, pt ->
        val e = liveLevels.getOrElse(idx) { 0f }
        if (isPlayingAudio && e > 0.1f) {
          drawCircle(
            color = primaryColor.copy(alpha = 0.35f + e * 0.45f),
            radius = 7f + e * 7f,
            center = pt,
            blendMode = BlendMode.Plus,
          )
        }
        drawCircle(color = Color.White, radius = 5.2f, center = pt)
        drawCircle(color = primaryColor, radius = 3.2f, center = pt)
      }
    }
  }
}
