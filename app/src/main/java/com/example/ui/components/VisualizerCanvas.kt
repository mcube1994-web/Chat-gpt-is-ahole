package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.audio.FftSnapshot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class VisualizerSceneMeta(
  val index: Int,
  val name: String,
  val engineDetail: String,
)

val VISUALIZER_SCENES = listOf(
  VisualizerSceneMeta(0, "1. Spectrum Matrix", "Vizz Neon 64-band log FFT + peak-hold & mirror floor"),
  VisualizerSceneMeta(1, "2. Circular Wave", "Vizz Core polar FFT ring + inner oscilloscope + shockwave"),
  VisualizerSceneMeta(2, "3. 3D Particle Field", "HyperWarp 3D starfield trails synced to Bass & Treble"),
  VisualizerSceneMeta(3, "4. Fluid Wave", "Harmonic 5-band aurora ribbons with live PCM ripples"),
  VisualizerSceneMeta(4, "5. Cosmic Nebula", "4-arm spiral galaxy + supernova core + treble sparks"),
  VisualizerSceneMeta(5, "6. Lissajous Scope", "Phosphor CRT stereo XY oscilloscope with afterglow"),
  VisualizerSceneMeta(6, "7. Hexagon Grid", "Reactive honeycomb pulse tiles mapped across 64 bins"),
  VisualizerSceneMeta(7, "8. DNA Double Helix", "3D rotating twin helix with FFT-scaled base rungs"),
  VisualizerSceneMeta(8, "9. Beat Radar", "Concentric sonar rings + sweeping sector + beat blips"),
  VisualizerSceneMeta(9, "10. Prism Kaleidoscope", "12-fold crystal geometry shards driven by HighMid/Treble"),
  VisualizerSceneMeta(10, "11. Synth Horizon", "Outrun 3D perspective sun + frequency ridge terrain"),
  VisualizerSceneMeta(11, "12. Plasma Arcs", "Twin-pole high-voltage lightning bolts on Treble & Beat"),
  VisualizerSceneMeta(12, "13. Orbital Gyroscope", "3D tilted Keplerian frequency rings + orbiting moons"),
  VisualizerSceneMeta(13, "14. Acoustic Ripples", "Interfering multi-emitter wavefronts pulsing on beat"),
  VisualizerSceneMeta(14, "15. Starburst Mandala", "Dual counter-rotating sacred lotus across 5 FFT bands"),
)

/**
 * Top 15 Vizz.fm-inspired real-time Audio Visualizers powered by 1024-pt FFT,
 * 128-pt PCM Waveform, 5 perceptual bands, Energy, and Spectral Flux Beat Detection.
 */
@Composable
fun VisualizerCanvas(
  snapshot: FftSnapshot,
  sceneIndex: Int,
  sensitivity: Float,
  bassResponse: Float,
  motionIntensity: Float,
  artworkUri: String? = null,
  modifier: Modifier = Modifier,
) {
  var timeSec by remember { mutableFloatStateOf(0f) }
  val peakHold = remember { FloatArray(64) }
  val radialPeak = remember { FloatArray(96) }
  val smoothSpec = remember { FloatArray(64) }

  LaunchedEffect(Unit) {
    var start = -1L
    while (true) {
      withFrameNanos { now ->
        if (start < 0L) start = now
        timeSec = (now - start) / 1_000_000_000f
      }
    }
  }

  val safeScene = ((sceneIndex % 15) + 15) % 15
  val active = snapshot.isPlayingAudio || snapshot.energy > 0.01f || snapshot.frameId > 0L && snapshot.bass > 0.005f
  val bass = (snapshot.bass * bassResponse * sensitivity).coerceIn(0f, 1.85f)
  val lowMid = (snapshot.lowMid * sensitivity).coerceIn(0f, 1.65f)
  val mid = (snapshot.mid * sensitivity).coerceIn(0f, 1.65f)
  val highMid = (snapshot.highMid * sensitivity).coerceIn(0f, 1.65f)
  val treble = (snapshot.treble * sensitivity).coerceIn(0f, 1.65f)
  val beat = (snapshot.beatIntensity * bassResponse).coerceIn(0f, 1.5f)
  val t = if (active) timeSec * (0.72f + motionIntensity * 0.62f) else timeSec * 0.08f

  for (b in 0 until 64) {
    val target = snapshot.spectrum[b]
    smoothSpec[b] = if (target > smoothSpec[b]) target else smoothSpec[b] * 0.82f + target * 0.18f
  }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val minPx = min(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
    val density = LocalDensity.current

    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      if (w <= 1f || h <= 1f) return@Canvas
      val cx = w * 0.5f
      val cy = h * 0.5f
      val minDim = min(w, h)

    when (safeScene) {
      0 -> {
        // 1. Vizz Spectrum Matrix: Dual-glow log FFT bars + reflection + peak-hold caps + horizon line
        val barCount = 52
        val barSlot = w / barCount
        val barW = barSlot * 0.64f
        val baseLine = h * 0.67f
        drawLine(
          color = Color(0xFF38BDF8).copy(alpha = 0.25f + beat * 0.35f),
          start = Offset(0f, baseLine + 1f),
          end = Offset(w, baseLine + 1f),
          strokeWidth = 2f + beat * 2f,
        )
        for (i in 0 until barCount) {
          val bin = ((i.toFloat() / barCount) * 63).toInt().coerceIn(0, 63)
          val raw = (smoothSpec[bin] * sensitivity * (if (bin < 12) bassResponse else 1f)).coerceIn(0f, 1f)
          if (raw > peakHold[bin]) peakHold[bin] = raw else peakHold[bin] = (peakHold[bin] * 0.945f).coerceAtLeast(raw)
          val barH = raw * (h * 0.50f) + 5f
          val x = i * barSlot + (barSlot - barW) * 0.5f
          val hueCol = Color.hsv((188f + i * 3.1f + t * 8f) % 360f, 0.88f, 1f)
          // Soft outer bloom bar
          drawRoundRect(
            color = hueCol.copy(alpha = 0.18f + raw * 0.16f),
            topLeft = Offset(x - 2f, baseLine - barH - 2f),
            size = Size(barW + 4f, barH + 4f),
            cornerRadius = CornerRadius(6f, 6f),
          )
          // Crisp core bar
          drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color.White.copy(0.88f), hueCol, hueCol.copy(0.45f)), baseLine - barH, baseLine),
            topLeft = Offset(x, baseLine - barH),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(4f, 4f),
          )
          // Mirrored floor reflection
          drawRoundRect(
            brush = Brush.verticalGradient(listOf(hueCol.copy(0.30f), Color.Transparent), baseLine + 3f, baseLine + 3f + barH * 0.38f),
            topLeft = Offset(x, baseLine + 3f),
            size = Size(barW, barH * 0.38f),
            cornerRadius = CornerRadius(4f, 4f),
          )
          // Peak hold cap
          val capY = baseLine - (peakHold[bin] * h * 0.50f + 11f)
          drawRect(Color.White.copy(if (active) 0.94f else 0.25f), Offset(x, capY), Size(barW, 3.2f))
        }
      }

      1 -> {
        // 2. Vizz.fm Circular Wave (Signature Exact Halo):
        // Ambient radial bokeh particles + pulsing bass shockwaves + 96 symmetric polar bars + radial peak dots + inner PCM waveform
        val baseR = minDim * (0.205f + bass * 0.068f)

        // Ambient Vizz bokeh particles radiating outward on bass & beat
        val bokehCount = 32
        for (p in 0 until bokehCount) {
          val phase = ((p * 0.137f + t * (0.22f + bass * 0.45f)) % 1f)
          val pAng = p * 2.39996f + t * 0.18f
          val pRad = baseR + phase * minDim * (0.28f + beat * 0.12f)
          val px = cx + cos(pAng) * pRad
          val py = cy + sin(pAng) * pRad
          val pCol = Color.hsv((190f + p * 11f + t * 20f) % 360f, 0.85f, 1f)
          val alpha = ((1f - phase) * (0.28f + treble * 0.52f)).coerceIn(0f, 0.85f)
          drawCircle(pCol.copy(alpha = alpha), radius = 1.8f + (1f - phase) * (2.5f + treble * 3.5f), center = Offset(px, py))
        }

        // Outer neon radial aura
        drawCircle(
          brush = Brush.radialGradient(
            listOf(Color(0xFF6366F1).copy(0.28f + beat * 0.28f), Color(0xFF06B6D4).copy(0.14f + bass * 0.16f), Color.Transparent),
            Offset(cx, cy),
            baseR * 1.95f,
          ),
          radius = baseR * 1.95f,
          center = Offset(cx, cy),
        )

        if (beat > 0.08f) {
          drawCircle(
            color = Color(0xFF38BDF8).copy(alpha = (beat * 0.52f).coerceAtMost(0.68f)),
            radius = baseR + beat * minDim * 0.26f,
            center = Offset(cx, cy),
            style = Stroke(width = 4.5f),
          )
          drawCircle(
            color = Color(0xFFF43F5E).copy(alpha = (beat * 0.38f).coerceAtMost(0.48f)),
            radius = baseR + beat * minDim * 0.15f,
            center = Offset(cx, cy),
            style = Stroke(width = 2.5f),
          )
        }

        val pts = 96
        val outerPath = Path()
        val innerPath = Path()
        for (i in 0..pts) {
          val ang = (i.toFloat() / pts) * (2f * PI.toFloat()) - PI.toFloat() * 0.5f
          // Symmetric left-right mirror like Vizz.fm polar halo
          val mirrorIdx = if (i <= pts / 2) i else pts - i
          val bin = ((mirrorIdx.toFloat() / (pts / 2)) * 63).toInt().coerceIn(0, 63)
          val rawSpec = (smoothSpec[bin] * sensitivity * (if (bin < 10) bassResponse else 1f)).coerceIn(0f, 1.35f)
          val idx = i % pts
          if (rawSpec > radialPeak[idx]) radialPeak[idx] = rawSpec else radialPeak[idx] *= 0.935f
          val amp = rawSpec * minDim * 0.185f
          val rOuter = baseR + amp
          val rInnerBase = baseR - amp * 0.18f
          val waveOffset = snapshot.waveform[(i * 127) / pts] * minDim * 0.045f * sensitivity
          val rInner = (baseR * 0.72f + waveOffset).coerceAtLeast(minDim * 0.06f)

          val px = cx + cos(ang) * rOuter
          val py = cy + sin(ang) * rOuter
          val ix = cx + cos(ang) * rInner
          val iy = cy + sin(ang) * rInner

          if (i < pts) {
            val col = Color.hsv((i * 3.75f + t * 24f) % 360f, 0.88f, 1f)
            val spokeStart = Offset(cx + cos(ang) * rInnerBase, cy + sin(ang) * rInnerBase)
            val spokeEnd = Offset(px, py)
            drawLine(col.copy(0.24f), spokeStart, spokeEnd, strokeWidth = 5.4f, cap = StrokeCap.Round)
            drawLine(col.copy(0.86f), spokeStart, spokeEnd, strokeWidth = 2.6f, cap = StrokeCap.Round)
            // Floating radial peak dot
            val peakR = baseR + radialPeak[idx] * minDim * 0.185f + 6f
            drawCircle(
              color = Color.White.copy(alpha = if (active) 0.78f else 0.25f),
              radius = 1.9f,
              center = Offset(cx + cos(ang) * peakR, cy + sin(ang) * peakR),
            )
          }

          if (i == 0) {
            outerPath.moveTo(px, py)
            innerPath.moveTo(ix, iy)
          } else {
            outerPath.lineTo(px, py)
            innerPath.lineTo(ix, iy)
          }
        }
        outerPath.close()
        innerPath.close()
        val sweep = Brush.sweepGradient(
          listOf(Color(0xFF6366F1), Color(0xFF06B6D4), Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFFF43F5E), Color(0xFF6366F1)),
          Offset(cx, cy),
        )
        drawPath(outerPath, sweep, style = Stroke(width = 4.2f + beat * 3f, join = StrokeJoin.Round))
        drawPath(innerPath, Color.White.copy(if (active) 0.88f else 0.35f), style = Stroke(width = 2.1f))
      }

      2 -> {
        // 3. 3D Particle Field (HyperWarp): Starfield with streak motion trails reactive to Bass velocity & Treble chroma
        val particleCount = 120
        val speed = if (active) (0.28f + bass * 1.35f + mid * 0.55f) * motionIntensity else 0.03f
        for (i in 0 until particleCount) {
          val seedX = cos(i * 12.9898f) * 1.45f
          val seedY = sin(i * 78.233f) * 1.45f
          val z = ((i * 0.073f - t * speed) % 1f).let { if (it <= 0.025f) it + 0.975f else it }
          val zPrev = (z + 0.045f + bass * 0.06f).coerceAtMost(1.05f)
          val px = cx + (seedX / z) * minDim * 0.38f
          val py = cy + (seedY / z) * minDim * 0.38f
          val prevX = cx + (seedX / zPrev) * minDim * 0.38f
          val prevY = cy + (seedY / zPrev) * minDim * 0.38f
          if (px in 0f..w && py in 0f..h) {
            val specVal = snapshot.spectrum[i % 64] * sensitivity
            val radius = ((1f - z) * (3.5f + specVal * 7.5f + treble * 4f)).coerceIn(1.2f, 15f)
            val col = Color.hsv((185f + i * 7f + t * 24f) % 360f, 0.82f, 1f).copy(alpha = ((1f - z) * 0.95f).coerceIn(0.12f, 1f))
            drawLine(col.copy(alpha = col.alpha * 0.55f), Offset(prevX, prevY), Offset(px, py), strokeWidth = radius * 0.65f, cap = StrokeCap.Round)
            drawCircle(col, radius = radius, center = Offset(px, py))
          }
        }
      }

      3 -> {
        // 4. Fluid Wave: 5 layered organic glowing ribbons mapped Bass->Treble + live PCM waveform
        val bands = listOf(bass, lowMid, mid, highMid, treble)
        val colors = listOf(Color(0xFF6366F1), Color(0xFF06B6D4), Color(0xFF10B981), Color(0xFFA855F7), Color(0xFFF43F5E))
        for (layer in 0..4) {
          val energy = bands[layer]
          val path = Path()
          val baseY = h * (0.28f + layer * 0.10f)
          for (s in 0..72) {
            val frac = s / 72f
            val px = frac * w
            val waveSample = snapshot.waveform[(frac * 127).toInt().coerceIn(0, 127)]
            val py =
              baseY +
                sin(frac * 6.5f + t * (1.2f + layer * 0.35f)) * (16f + energy * h * 0.12f) +
                cos(frac * 12f - t * 0.8f) * (6f + lowMid * 14f) +
                waveSample * (30f * sensitivity)
            if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
          }
          drawPath(path, colors[layer].copy(0.24f), style = Stroke(width = 11f + beat * 4f, join = StrokeJoin.Round))
          drawPath(path, colors[layer].copy(0.88f), style = Stroke(width = 3.5f + beat * 2f, join = StrokeJoin.Round))
          path.lineTo(w, h)
          path.lineTo(0f, h)
          path.close()
          drawPath(path, Brush.verticalGradient(listOf(colors[layer].copy(0.14f + energy * 0.1f), Color.Transparent), baseY, h))
        }
      }

      4 -> {
        // 5. Cosmic Nebula: spiral arms + glowing supernova core + orbital treble stardust
        val coreR = minDim * (0.11f + bass * 0.12f + beat * 0.08f)
        drawCircle(
          brush = Brush.radialGradient(
            listOf(Color.White, Color(0xFFA855F7).copy(0.68f), Color(0xFF6366F1).copy(0.24f), Color.Transparent),
            Offset(cx, cy),
            coreR * 2.5f,
          ),
          radius = coreR * 2.5f,
          center = Offset(cx, cy),
        )
        for (arm in 0..3) {
          for (step in 1..30) {
            val bin = (step * 2) % 64
            val amp = snapshot.spectrum[bin] * sensitivity
            val dist = step * (minDim * 0.0145f) + amp * 28f
            val angle = arm * (PI.toFloat() / 2f) + step * 0.23f + t * (0.75f + mid * 0.5f)
            val sx = cx + cos(angle) * dist
            val sy = cy + sin(angle) * dist
            val col = if (step % 2 == 0) Color(0xFF38BDF8) else Color(0xFFF472B6)
            drawCircle(col.copy((0.25f + amp * 0.7f).coerceIn(0.1f, 0.95f)), radius = 2.5f + amp * 8f + treble * 3.5f, center = Offset(sx, sy))
          }
        }
      }

      5 -> {
        // 6. Lissajous Scope: Phosphor CRT stereo-phase XY oscilloscope with glow pass
        val path = Path()
        val steps = 128
        val rx = w * (0.34f + mid * 0.1f)
        val ry = h * (0.30f + bass * 0.1f)
        for (i in 0..steps) {
          val w1 = snapshot.waveform[i % 128] * sensitivity
          val w2 = snapshot.waveform[(i + 32) % 128] * sensitivity
          val ang = (i.toFloat() / steps) * (2f * PI.toFloat())
          val px = cx + sin(ang * 2f + t) * rx * (0.62f + w1 * 0.48f)
          val py = cy + cos(ang * 3f - t * 0.75f) * ry * (0.62f + w2 * 0.48f)
          if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        drawCircle(Color(0xFF10B981).copy(0.15f + beat * 0.2f), radius = minDim * 0.36f, center = Offset(cx, cy), style = Stroke(1.2f))
        drawPath(path, Color(0xFF10B981).copy(0.28f), style = Stroke(width = 10f + beat * 5f, join = StrokeJoin.Round))
        drawPath(path, Color(0xFF34D399), style = Stroke(width = 3.2f + beat * 2f, join = StrokeJoin.Round))
      }

      6 -> {
        // 7. Hexagon Grid: Honeycomb nodes pulsing with mapped 64-bin FFT brightness
        val cols = 8
        val rows = 6
        val hexR = min(w / (cols * 1.85f), h / (rows * 2.05f))
        var idx = 0
        val startX = cx - (cols - 1) * hexR * 0.875f
        val startY = cy - (rows - 1) * hexR * 0.78f
        for (r in 0 until rows) {
          for (c in 0 until cols) {
            val bin = idx % 64
            idx++
            val amp = snapshot.spectrum[bin] * sensitivity
            val x = startX + c * hexR * 1.75f + (if (r % 2 == 1) hexR * 0.875f else 0f)
            val y = startY + r * hexR * 1.56f
            val rScaled = hexR * (0.38f + amp * 0.54f + beat * 0.1f)
            val hex = Path().apply {
              for (k in 0..5) {
                val a = k * (PI.toFloat() / 3f) + PI.toFloat() / 6f
                val hx = x + cos(a) * rScaled
                val hy = y + sin(a) * rScaled
                if (k == 0) moveTo(hx, hy) else lineTo(hx, hy)
              }
              close()
            }
            val col = Color.hsv((165f + bin * 3.1f + t * 12f) % 360f, 0.85f, 0.98f)
            drawPath(hex, col.copy(0.18f + amp * 0.55f))
            drawPath(hex, col.copy(0.88f), style = Stroke(2f))
          }
        }
      }

      7 -> {
        // 8. DNA Double Helix: twin 3D rotating strands with depth-scaled nodes & FFT rungs
        val nodes = 28
        for (i in 0 until nodes) {
          val frac = i / (nodes - 1f)
          val x = w * 0.08f + frac * w * 0.84f
          val amp = snapshot.spectrum[(i * 2) % 64] * sensitivity
          val phase = frac * 7.2f + t * 2.3f
          val depth1 = cos(phase)
          val depth2 = cos(phase + PI.toFloat())
          val spread = h * (0.15f + amp * 0.18f)
          val y1 = cy + sin(phase) * spread
          val y2 = cy + sin(phase + PI.toFloat()) * spread
          drawLine(Color(0xFF94A3B8).copy(0.35f + amp * 0.55f), Offset(x, y1), Offset(x, y2), strokeWidth = 2.4f + amp * 2f)
          drawCircle(Color(0xFF06B6D4).copy(0.6f + depth1 * 0.35f), radius = 4.5f + amp * 8f + depth1 * 1.5f, center = Offset(x, y1))
          drawCircle(Color(0xFFF43F5E).copy(0.6f + depth2 * 0.35f), radius = 4.5f + amp * 8f + depth2 * 1.5f, center = Offset(x, y2))
        }
      }

      8 -> {
        // 9. Beat Radar: concentric sonar rings + sweeping sector + active peak blips
        for (ring in 1..5) {
          val r = minDim * 0.082f * ring + beat * 14f
          val amp = snapshot.spectrum[(ring * 11) % 64] * sensitivity
          drawCircle(Color(0xFF10B981).copy(0.24f + amp * 0.56f), radius = r, center = Offset(cx, cy), style = Stroke(2.2f + amp * 3.8f))
        }
        val sweepAng = t * 2.5f
        val maxR = minDim * 0.43f
        val beamEnd = Offset(cx + cos(sweepAng) * maxR, cy + sin(sweepAng) * maxR)
        drawLine(Color(0xFF34D399), Offset(cx, cy), beamEnd, strokeWidth = 4f, cap = StrokeCap.Round)
        // Radar frequency targets
        for (k in 0..5) {
          val bin = (k * 10 + 3) % 64
          val e = snapshot.spectrum[bin] * sensitivity
          if (e > 0.25f) {
            val a = k * 1.05f + 0.4f
            val rr = maxR * (0.28f + e * 0.65f)
            drawCircle(Color(0xFF6EE7B7).copy(e.coerceIn(0.2f, 0.95f)), radius = 4f + e * 6f, center = Offset(cx + cos(a) * rr, cy + sin(a) * rr))
          }
        }
        if (beat > 0.18f) {
          drawCircle(Color(0xFF34D399).copy(beat * 0.42f), radius = maxR * beat, center = Offset(cx, cy), style = Stroke(5f))
        }
      }

      9 -> {
        // 10. Prism Kaleidoscope: 12-fold symmetric crystal shards driven by HighMid/Treble
        val folds = 12
        for (f in 0 until folds) {
          val baseAng = f * (2f * PI.toFloat() / folds) + t * 0.55f
          for (layer in 1..4) {
            val amp = snapshot.spectrum[(layer * 13) % 64] * sensitivity
            val r1 = minDim * (0.075f * layer)
            val r2 = r1 + minDim * (0.06f + amp * 0.15f)
            val shard = Path().apply {
              moveTo(cx + cos(baseAng) * r1, cy + sin(baseAng) * r1)
              lineTo(cx + cos(baseAng + 0.22f) * r2, cy + sin(baseAng + 0.22f) * r2)
              lineTo(cx + cos(baseAng - 0.22f) * r2, cy + sin(baseAng - 0.22f) * r2)
              close()
            }
            val col = Color.hsv((f * 30f + layer * 35f + t * 28f) % 360f, 0.88f, 1f)
            drawPath(shard, col.copy(0.22f + amp * 0.48f))
            drawPath(shard, col.copy(0.92f), style = Stroke(1.8f))
          }
        }
      }

      10 -> {
        // 11. Synth Horizon: Glowing retro sun + 3D perspective synth grid + mountain frequency ridges
        val horizonY = h * 0.44f
        val sunR = minDim * (0.19f + bass * 0.05f)
        drawCircle(
          brush = Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFF97316), Color(0xFFEC4899)), horizonY - sunR, horizonY + sunR * 0.4f),
          radius = sunR,
          center = Offset(cx, horizonY - sunR * 0.25f),
        )
        // Perspective ground rays below horizon
        for (g in -6..6) {
          drawLine(
            color = Color(0xFFA855F7).copy(0.32f),
            start = Offset(cx + g * (w * 0.03f), horizonY),
            end = Offset(cx + g * (w * 0.18f), h),
            strokeWidth = 1.6f,
          )
        }
        for (row in 0..7) {
          val depth = (row + 1) / 8f
          val baseY = h * (0.40f + depth * 0.48f)
          val path = Path()
          for (i in 0..36) {
            val frac = i / 36f
            val px = frac * w
            val bin = ((frac * 63).toInt() + row * 5) % 64
            val elev = snapshot.spectrum[bin] * sensitivity * (16f + depth * 72f)
            val py = baseY - elev
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
          }
          val col = Color.hsv((275f - depth * 85f), 0.92f, 1f)
          drawPath(path, col.copy(0.4f + depth * 0.6f), style = Stroke(2.4f))
        }
      }

      11 -> {
        // 12. Plasma Arcs: Twin Tesla orbs + fractal high-voltage lightning bolts driven by Treble & Beat
        val orbL = Offset(w * 0.08f, cy)
        val orbR = Offset(w * 0.92f, cy)
        drawCircle(Color(0xFFA855F7).copy(0.4f + beat * 0.5f), radius = 16f + bass * 18f, center = orbL)
        drawCircle(Color(0xFF38BDF8).copy(0.4f + beat * 0.5f), radius = 16f + treble * 18f, center = orbR)
        val poles = 3
        for (p in 0 until poles) {
          val yStart = h * (0.28f + p * 0.22f)
          val bolt = Path().apply {
            moveTo(orbL.x, cy)
            for (seg in 1..22) {
              val frac = seg / 23f
              val bin = (seg * 3 + p * 11) % 64
              val envelope = sin(frac * PI.toFloat())
              val jitter = (snapshot.spectrum[bin] * sensitivity + treble * 0.55f) * sin(seg * 4.9f + t * 20f) * h * 0.22f * envelope
              val base = cy + (yStart - cy) * envelope
              lineTo(orbL.x + frac * (orbR.x - orbL.x), base + jitter)
            }
            lineTo(orbR.x, cy)
          }
          val col = if (p == 1) Color(0xFF38BDF8) else Color(0xFFA855F7)
          drawPath(bolt, col.copy(0.32f), style = Stroke(11f + beat * 6f, join = StrokeJoin.Round))
          drawPath(bolt, Color.White.copy(if (active) 0.92f else 0.25f), style = Stroke(2.4f, join = StrokeJoin.Round))
        }
      }

      12 -> {
        // 13. Orbital Gyroscope: 5 rotating eccentric rings + orbiting moons scaled by perceptual bands
        val bands = listOf(bass, lowMid, mid, highMid, treble)
        val colors = listOf(Color(0xFFF43F5E), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF6366F1))
        for (i in 0..4) {
          val amp = bands[i]
          val rx = minDim * (0.14f + i * 0.062f + amp * 0.055f)
          val ry = rx * (0.42f + 0.45f * sin(t * (0.85f + i * 0.28f) + amp * 2f))
          drawOval(
            color = colors[i].copy(0.65f + amp * 0.35f),
            topLeft = Offset(cx - rx, cy - ry),
            size = Size(rx * 2f, ry * 2f),
            style = Stroke(width = 3f + amp * 4f),
          )
          val moonAng = t * (1.4f + i * 0.35f) + i
          drawCircle(
            color = colors[i],
            radius = 5f + amp * 7f,
            center = Offset(cx + cos(moonAng) * rx, cy + sin(moonAng) * ry),
          )
        }
      }

      13 -> {
        // 14. Acoustic Ripples: 3 interfering wave emitters pulsing with Bass, Mid & Treble
        val centers = listOf(
          Offset(w * 0.28f, h * 0.46f) to bass,
          Offset(w * 0.50f, h * 0.56f) to mid,
          Offset(w * 0.72f, h * 0.46f) to treble,
        )
        centers.forEachIndexed { idx, (pt, energy) ->
          val col = listOf(Color(0xFF6366F1), Color(0xFF10B981), Color(0xFF06B6D4))[idx]
          drawCircle(col.copy(0.85f), radius = 6f + energy * 10f, center = pt)
          for (r in 1..4) {
            val phase = ((t * (0.58f + energy * 0.85f) + r * 0.25f) % 1f)
            val rad = phase * minDim * 0.38f
            drawCircle(col.copy((1f - phase) * (0.35f + energy * 0.55f)), radius = rad, center = pt, style = Stroke(2.5f + beat * 2.2f))
          }
        }
      }

      else -> {
        // 15. Starburst Mandala: Dual-layer counter-rotating 16-petal lotus geometry
        val petals = 16
        for (i in 0 until petals) {
          val ang = i * (2f * PI.toFloat() / petals) + t * 0.35f
          val amp = snapshot.spectrum[(i * 4) % 64] * sensitivity
          val len = minDim * (0.17f + amp * 0.28f + beat * 0.08f)
          val tip = Offset(cx + cos(ang) * len, cy + sin(ang) * len)
          val left = Offset(cx + cos(ang - 0.16f) * (len * 0.55f), cy + sin(ang - 0.16f) * (len * 0.55f))
          val right = Offset(cx + cos(ang + 0.16f) * (len * 0.55f), cy + sin(ang + 0.16f) * (len * 0.55f))
          val path = Path().apply {
            moveTo(cx, cy)
            lineTo(left.x, left.y)
            lineTo(tip.x, tip.y)
            lineTo(right.x, right.y)
            close()
          }
          val col = Color.hsv((i * 22.5f + t * 18f) % 360f, 0.88f, 1f)
          drawPath(path, col.copy(0.22f + amp * 0.48f))
          drawPath(path, col.copy(0.92f), style = Stroke(1.8f))
        }
        // Inner counter-rotating 8-petal core
        for (j in 0 until 8) {
          val ang = j * (2f * PI.toFloat() / 8f) - t * 0.55f
          val amp = snapshot.spectrum[(j * 7) % 64] * sensitivity
          val innerLen = minDim * (0.09f + amp * 0.13f + beat * 0.05f)
          drawLine(
            Color.White.copy(0.75f),
            Offset(cx, cy),
            Offset(cx + cos(ang) * innerLen, cy + sin(ang) * innerLen),
            strokeWidth = 2.5f,
            cap = StrokeCap.Round,
          )
        }
      }
    }
    }

    // Vizz.fm signature pulsing center Album Artwork / Vinyl disc for Circular Wave (Scene 1)
    if (safeScene == 1 && minPx > 0f) {
      val discSizeDp = with(density) { (minPx * 0.30f).toDp() }.coerceIn(56.dp, 168.dp)
      val scalePulse = 1f + bass * 0.14f + beat * 0.09f
      Box(
        modifier =
          Modifier.align(Alignment.Center)
            .size(discSizeDp)
            .graphicsLayer {
              scaleX = scalePulse
              scaleY = scalePulse
              rotationZ = if (active) (timeSec * 14f) % 360f else 0f
            }
            .clip(CircleShape)
            .background(
              Brush.radialGradient(
                listOf(Color(0xFF1E1B4B), Color(0xFF090D16), Color(0xFF020617))
              )
            )
            .border(2.dp, Color.White.copy(alpha = 0.58f), CircleShape),
        contentAlignment = Alignment.Center,
      ) {
        if (!artworkUri.isNullOrBlank()) {
          AsyncImage(
            model = artworkUri,
            contentDescription = "Track artwork",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            imageVector = Icons.Rounded.GraphicEq,
            contentDescription = "Vizz core",
            tint = Color(0xFF38BDF8),
            modifier = Modifier.size(discSizeDp * 0.44f),
          )
        }
      }
    }
  }
}
