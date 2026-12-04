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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.audio.FftSnapshot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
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

      // Shared atmospheric neon stage aura behind all visualizers (except scene 1 which has its own tailored aura)
      if (safeScene != 1) {
        val auraCol1 = Color.hsv((safeScene * 27f + t * 14f) % 360f, 0.85f, 1f)
        val auraCol2 = Color.hsv((safeScene * 27f + 75f + t * 14f) % 360f, 0.85f, 1f)
        drawCircle(
          brush = Brush.radialGradient(
            listOf(
              auraCol1.copy(alpha = 0.20f + beat * 0.24f),
              auraCol2.copy(alpha = 0.10f + bass * 0.14f),
              Color.Transparent,
            ),
            Offset(cx, cy),
            minDim * (0.72f + bass * 0.18f),
          ),
          radius = minDim * (0.72f + bass * 0.18f),
          center = Offset(cx, cy),
          blendMode = BlendMode.Plus,
        )
      }

    when (safeScene) {
      0 -> {
        // 1. Vizz Spectrum Matrix Pro: Additive neon bloom log FFT bars + smooth contour spline + reflection + beat embers
        val barCount = 56
        val barSlot = w / barCount
        val barW = barSlot * 0.62f
        val baseLine = h * 0.67f
        val topEnvelopePts = ArrayList<Offset>(barCount)

        drawLine(
          color = Color(0xFF38BDF8).copy(alpha = 0.34f + beat * 0.48f),
          start = Offset(0f, baseLine + 1f),
          end = Offset(w, baseLine + 1f),
          strokeWidth = 3f + beat * 3f,
          blendMode = BlendMode.Plus,
        )
        for (i in 0 until barCount) {
          val bin = ((i.toFloat() / barCount) * 63).toInt().coerceIn(0, 63)
          val raw = (smoothSpec[bin] * sensitivity * (if (bin < 12) bassResponse else 1f)).coerceIn(0f, 1f)
          if (raw > peakHold[bin]) peakHold[bin] = raw else peakHold[bin] = (peakHold[bin] * 0.945f).coerceAtLeast(raw)
          val barH = raw * (h * 0.52f) + 5f
          val x = i * barSlot + (barSlot - barW) * 0.5f
          val barTopY = baseLine - barH
          topEnvelopePts.add(Offset(x + barW * 0.5f, barTopY))
          val hueCol = Color.hsv((186f + i * 3.1f + t * 14f) % 360f, 0.90f, 1f)
          // Additive outer bloom bar
          drawRoundRect(
            color = hueCol.copy(alpha = 0.28f + raw * 0.28f),
            topLeft = Offset(x - 3.5f, barTopY - 3.5f),
            size = Size(barW + 7f, barH + 7f),
            cornerRadius = CornerRadius(8f, 8f),
            blendMode = BlendMode.Plus,
          )
          // Hot electric core bar
          drawRoundRect(
            brush = Brush.verticalGradient(listOf(Color.White.copy(0.96f), hueCol, hueCol.copy(0.45f)), barTopY, baseLine),
            topLeft = Offset(x, barTopY),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(4f, 4f),
          )
          // Additive mirrored floor reflection
          drawRoundRect(
            brush = Brush.verticalGradient(listOf(hueCol.copy(0.42f), Color.Transparent), baseLine + 3f, baseLine + 3f + barH * 0.45f),
            topLeft = Offset(x, baseLine + 3f),
            size = Size(barW, barH * 0.45f),
            cornerRadius = CornerRadius(4f, 4f),
            blendMode = BlendMode.Plus,
          )
          // Peak hold cap
          val capY = baseLine - (peakHold[bin] * h * 0.52f + 11f)
          drawRect(Color.White.copy(if (active) 0.98f else 0.28f), Offset(x, capY), Size(barW, 3.4f))
        }
        // Smooth glowing envelope spline gliding across the peaks
        val envPath = buildSmoothOpenPath(topEnvelopePts)
        drawPath(envPath, Color(0xFF38BDF8).copy(0.32f + beat * 0.25f), style = Stroke(8f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        drawPath(envPath, Color.White.copy(if (active) 0.85f else 0.25f), style = Stroke(2.2f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        // Floating beat sparks
        for (sp in 0 until 24) {
          val ph = ((sp * 0.17f + t * (0.35f + treble * 0.6f)) % 1f)
          val sx = ((sp * 0.618f) % 1f) * w
          val sy = baseLine - ph * h * 0.62f
          val sCol = Color.hsv((190f + sp * 13f + t * 20f) % 360f, 0.85f, 1f)
          drawCircle(sCol.copy((1f - ph) * (0.4f + beat * 0.5f)), radius = 2.2f + treble * 3f, center = Offset(sx, sy), blendMode = BlendMode.Plus)
        }
      }

      1 -> {
        // 2. Vizz.fm Circular Wave (Studio-Grade Exact Signature):
        // Additive radial bloom + quadratic-smoothed closed sound contour + 96 symmetric glowing polar bars
        // + peak corona dots + inner PCM waveform + multi-depth radiating bokeh particles
        val baseR = minDim * (0.205f + bass * 0.068f + beat * 0.022f)

        // Outer neon additive radial aura
        drawCircle(
          brush = Brush.radialGradient(
            listOf(
              Color(0xFF6366F1).copy(0.34f + beat * 0.34f),
              Color(0xFF06B6D4).copy(0.18f + bass * 0.22f),
              Color.Transparent,
            ),
            Offset(cx, cy),
            baseR * 2.15f,
          ),
          radius = baseR * 2.15f,
          center = Offset(cx, cy),
          blendMode = BlendMode.Plus,
        )

        // Radiating Vizz starburst bokeh particles with additive halo
        val bokehCount = 48
        for (p in 0 until bokehCount) {
          val speedFactor = 0.20f + bass * 0.48f + beat * 0.32f
          val phase = ((p * 0.137f + t * speedFactor) % 1f)
          val pAng = p * 2.39996f + t * (0.14f + treble * 0.18f)
          val pRad = baseR * 0.92f + phase * minDim * (0.34f + beat * 0.14f)
          val px = cx + cos(pAng) * pRad
          val py = cy + sin(pAng) * pRad
          val pCol = Color.hsv((185f + p * 8.5f + t * 22f) % 360f, 0.88f, 1f)
          val alpha = ((1f - phase) * (0.30f + treble * 0.58f + beat * 0.22f)).coerceIn(0f, 0.92f)
          val rCore = 1.6f + (1f - phase) * (2.6f + treble * 3.8f)
          drawCircle(
            color = pCol.copy(alpha = alpha * 0.42f),
            radius = rCore * 2.3f,
            center = Offset(px, py),
            blendMode = BlendMode.Plus,
          )
          drawCircle(
            color = Color.White.copy(alpha = alpha * 0.85f),
            radius = rCore,
            center = Offset(px, py),
            blendMode = BlendMode.Plus,
          )
        }

        // Triple concentric beat shockwaves
        if (beat > 0.06f) {
          drawCircle(
            color = Color(0xFF38BDF8).copy(alpha = (beat * 0.58f).coerceAtMost(0.75f)),
            radius = baseR + beat * minDim * 0.27f,
            center = Offset(cx, cy),
            style = Stroke(width = 5.5f),
            blendMode = BlendMode.Plus,
          )
          drawCircle(
            color = Color(0xFFF43F5E).copy(alpha = (beat * 0.44f).coerceAtMost(0.55f)),
            radius = baseR + beat * minDim * 0.16f,
            center = Offset(cx, cy),
            style = Stroke(width = 3.2f),
            blendMode = BlendMode.Plus,
          )
        }

        val pts = 96
        val outerPts = ArrayList<Offset>(pts)
        val innerPts = ArrayList<Offset>(pts)
        for (i in 0 until pts) {
          val ang = (i.toFloat() / pts) * (2f * PI.toFloat()) - PI.toFloat() * 0.5f
          val mirrorIdx = if (i <= pts / 2) i else pts - i
          val bin = ((mirrorIdx.toFloat() / (pts / 2)) * 63).toInt().coerceIn(0, 63)
          val rawSpec = (smoothSpec[bin] * sensitivity * (if (bin < 10) bassResponse else 1f)).coerceIn(0f, 1.38f)
          if (rawSpec > radialPeak[i]) radialPeak[i] = rawSpec else radialPeak[i] *= 0.938f

          val amp = rawSpec * minDim * 0.195f
          val rOuter = baseR + amp
          val rInnerBase = baseR - amp * 0.16f
          val waveOffset = snapshot.waveform[(i * 127) / pts] * minDim * 0.048f * sensitivity
          val rInner = (baseR * 0.72f + waveOffset).coerceAtLeast(minDim * 0.06f)

          val px = cx + cos(ang) * rOuter
          val py = cy + sin(ang) * rOuter
          outerPts.add(Offset(px, py))
          innerPts.add(Offset(cx + cos(ang) * rInner, cy + sin(ang) * rInner))

          val col = Color.hsv((i * 3.75f + t * 24f) % 360f, 0.90f, 1f)
          val spokeStart = Offset(cx + cos(ang) * rInnerBase, cy + sin(ang) * rInnerBase)
          val spokeEnd = Offset(px, py)
          // Additive bloom halo + crisp core spoke
          drawLine(col.copy(0.32f), spokeStart, spokeEnd, strokeWidth = 6.6f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
          drawLine(col.copy(0.90f), spokeStart, spokeEnd, strokeWidth = 2.6f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)

          // Floating radial peak corona dot
          val peakR = baseR + radialPeak[i] * minDim * 0.195f + 7f
          drawCircle(
            color = Color.White.copy(alpha = if (active) 0.85f else 0.25f),
            radius = 2.0f,
            center = Offset(cx + cos(ang) * peakR, cy + sin(ang) * peakR),
            blendMode = BlendMode.Plus,
          )
        }

        val outerPath = buildSmoothClosedPath(outerPts)
        val innerPath = buildSmoothClosedPath(innerPts)
        val sweep = Brush.sweepGradient(
          listOf(Color(0xFF6366F1), Color(0xFF06B6D4), Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFFF43F5E), Color(0xFF6366F1)),
          Offset(cx, cy),
        )
        // Translucent chromatic aurora fill + thick additive outer bloom + crisp white-tinted contour
        drawPath(outerPath, sweep, alpha = if (active) 0.16f + bass * 0.14f else 0.06f, blendMode = BlendMode.Plus)
        drawPath(outerPath, sweep, style = Stroke(width = 10f + beat * 4f, join = StrokeJoin.Round), alpha = 0.26f, blendMode = BlendMode.Plus)
        drawPath(outerPath, sweep, style = Stroke(width = 3.8f + beat * 2.4f, join = StrokeJoin.Round))
        drawPath(innerPath, Color.White.copy(if (active) 0.90f else 0.35f), style = Stroke(width = 2.2f), blendMode = BlendMode.Plus)
      }

      2 -> {
        // 3. 3D Particle Field (HyperWarp Pro): Warp tunnel depth rings + 160 streak trails + singularity flare
        val ringCount = 7
        for (r in 0 until ringCount) {
          val rz = ((r / ringCount.toFloat() - t * (0.28f + bass * 0.42f)) % 1f).let { if (it <= 0.05f) it + 0.95f else it }
          val rad = (1f - rz) * minDim * (0.62f + beat * 0.14f)
          val rCol = Color.hsv((195f + r * 28f + t * 22f) % 360f, 0.88f, 1f)
          drawCircle(
            color = rCol.copy(alpha = ((1f - rz) * (0.22f + mid * 0.35f)).coerceIn(0.04f, 0.55f)),
            radius = rad,
            center = Offset(cx, cy),
            style = Stroke(width = (1f - rz) * (3.5f + beat * 2.5f)),
            blendMode = BlendMode.Plus,
          )
        }
        val particleCount = 160
        val speed = if (active) (0.32f + bass * 1.55f + mid * 0.55f) * motionIntensity else 0.03f
        for (i in 0 until particleCount) {
          val seedX = cos(i * 12.9898f) * 1.55f
          val seedY = sin(i * 78.233f) * 1.55f
          val z = ((i * 0.067f - t * speed) % 1f).let { if (it <= 0.022f) it + 0.978f else it }
          val zPrev = (z + 0.065f + bass * 0.085f).coerceAtMost(1.06f)
          val px = cx + (seedX / z) * minDim * 0.38f
          val py = cy + (seedY / z) * minDim * 0.38f
          val prevX = cx + (seedX / zPrev) * minDim * 0.38f
          val prevY = cy + (seedY / zPrev) * minDim * 0.38f
          if (px in 0f..w && py in 0f..h) {
            val specVal = smoothSpec[i % 64] * sensitivity
            val radius = ((1f - z) * (3.4f + specVal * 8.5f + treble * 4.5f)).coerceIn(1.2f, 16f)
            val col = Color.hsv((185f + i * 7f + t * 24f) % 360f, 0.88f, 1f).copy(alpha = ((1f - z) * 0.95f).coerceIn(0.14f, 1f))
            drawLine(col.copy(alpha = col.alpha * 0.58f), Offset(prevX, prevY), Offset(px, py), strokeWidth = radius * 0.95f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
            drawCircle(col, radius = radius * 1.35f, center = Offset(px, py), blendMode = BlendMode.Plus)
            drawCircle(Color.White.copy(alpha = col.alpha * 0.85f), radius = radius * 0.52f, center = Offset(px, py), blendMode = BlendMode.Plus)
          }
        }
        // Central warp core flare
        drawCircle(
          brush = Brush.radialGradient(listOf(Color.White.copy(0.75f + beat * 0.25f), Color(0xFF38BDF8).copy(0.35f), Color.Transparent), Offset(cx, cy), minDim * 0.14f),
          radius = minDim * (0.09f + bass * 0.07f),
          center = Offset(cx, cy),
          blendMode = BlendMode.Plus,
        )
      }

      3 -> {
        // 4. Fluid Wave (Aurora Silk Ribbons): 6 smoothed additive ribbons + shimmer fireflies + beat shockwave
        val bands = listOf(bass, lowMid, mid, highMid, treble, (bass + treble) * 0.55f)
        val colors = listOf(Color(0xFF6366F1), Color(0xFF06B6D4), Color(0xFF10B981), Color(0xFFA855F7), Color(0xFFF43F5E), Color(0xFFF59E0B))
        for (layer in 0..5) {
          val energy = bands[layer]
          val pts = ArrayList<Offset>(65)
          val baseY = h * (0.24f + layer * 0.092f)
          for (s in 0..64) {
            val frac = s / 64f
            val px = frac * w
            val waveSample = snapshot.waveform[(frac * 127).toInt().coerceIn(0, 127)]
            val py =
              baseY +
                sin(frac * 6.5f + t * (1.25f + layer * 0.34f)) * (14f + energy * h * 0.125f) +
                cos(frac * 12f - t * 0.85f) * (6f + lowMid * 15f) +
                waveSample * (36f * sensitivity)
            pts.add(Offset(px, py))
          }
          val path = buildSmoothOpenPath(pts)
          drawPath(path, colors[layer].copy(0.30f + beat * 0.15f), style = Stroke(width = 16f + beat * 6f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
          drawPath(path, colors[layer].copy(0.95f), style = Stroke(width = 4f + beat * 2.2f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
          drawPath(path, Color.White.copy(if (active) 0.55f else 0.18f), style = Stroke(width = 1.4f), blendMode = BlendMode.Plus)
          path.lineTo(w, h)
          path.lineTo(0f, h)
          path.close()
          drawPath(path, Brush.verticalGradient(listOf(colors[layer].copy(0.18f + energy * 0.14f), Color.Transparent), baseY, h))
        }
        for (m in 0 until 28) {
          val mx = ((m * 0.37f + t * 0.07f) % 1f) * w
          val my = h * (0.22f + ((m * 0.53f) % 0.65f)) + sin(t * 2f + m) * 14f
          val col = colors[m % colors.size]
          drawCircle(col.copy(0.42f + treble * 0.45f), radius = 4f + treble * 6f, center = Offset(mx, my), blendMode = BlendMode.Plus)
          drawCircle(Color.White.copy(0.85f), radius = 1.8f, center = Offset(mx, my), blendMode = BlendMode.Plus)
        }
      }

      4 -> {
        // 5. Cosmic Nebula Supernova: 4 spiral star arms + additive nebular dust clouds + beat shockwaves + core
        val coreR = minDim * (0.12f + bass * 0.12f + beat * 0.08f)
        drawCircle(
          brush = Brush.radialGradient(
            listOf(Color.White, Color(0xFFA855F7).copy(0.75f), Color(0xFF06B6D4).copy(0.32f), Color.Transparent),
            Offset(cx, cy),
            coreR * 2.8f,
          ),
          radius = coreR * 2.8f,
          center = Offset(cx, cy),
          blendMode = BlendMode.Plus,
        )
        if (beat > 0.08f) {
          drawCircle(
            color = Color(0xFF38BDF8).copy((beat * 0.55f).coerceAtMost(0.75f)),
            radius = coreR + beat * minDim * 0.30f,
            center = Offset(cx, cy),
            style = Stroke(width = 4.5f),
            blendMode = BlendMode.Plus,
          )
        }
        for (arm in 0..3) {
          for (step in 1..38) {
            val bin = (step * 2) % 64
            val amp = smoothSpec[bin] * sensitivity
            val dist = step * (minDim * 0.0125f) + amp * 30f
            val angle = arm * (PI.toFloat() / 2f) + step * 0.21f + t * (0.72f + mid * 0.5f)
            val sx = cx + cos(angle) * dist
            val sy = cy + sin(angle) * dist
            val col = Color.hsv((195f + arm * 42f + step * 3.5f + t * 18f) % 360f, 0.88f, 1f)
            val rStar = 2.6f + amp * 8.5f + treble * 3.5f
            drawCircle(col.copy((0.20f + amp * 0.38f).coerceIn(0.08f, 0.65f)), radius = rStar * 2.2f, center = Offset(sx, sy), blendMode = BlendMode.Plus)
            drawCircle(Color.White.copy((0.45f + amp * 0.5f).coerceIn(0.2f, 0.95f)), radius = rStar * 0.55f, center = Offset(sx, sy), blendMode = BlendMode.Plus)
          }
        }
      }

      5 -> {
        // 6. Lissajous Scope Pro: Dual-trace additive neon phosphor CRT curves + calibrated HUD reticle
        drawCircle(Color(0xFF10B981).copy(0.20f + beat * 0.25f), radius = minDim * 0.40f, center = Offset(cx, cy), style = Stroke(1.6f), blendMode = BlendMode.Plus)
        drawCircle(Color(0xFF06B6D4).copy(0.14f + mid * 0.20f), radius = minDim * 0.25f, center = Offset(cx, cy), style = Stroke(1.2f), blendMode = BlendMode.Plus)
        drawLine(Color(0xFF10B981).copy(0.16f), Offset(cx - minDim * 0.42f, cy), Offset(cx + minDim * 0.42f, cy), strokeWidth = 1f)
        drawLine(Color(0xFF10B981).copy(0.16f), Offset(cx, cy - minDim * 0.42f), Offset(cx, cy + minDim * 0.42f), strokeWidth = 1f)

        val steps = 128
        val ptsPrimary = ArrayList<Offset>(steps + 1)
        val ptsHarmonic = ArrayList<Offset>(steps + 1)
        val rx = w * (0.34f + mid * 0.11f)
        val ry = h * (0.31f + bass * 0.11f)
        for (i in 0..steps) {
          val w1 = snapshot.waveform[i % 128] * sensitivity
          val w2 = snapshot.waveform[(i + 32) % 128] * sensitivity
          val ang = (i.toFloat() / steps) * (2f * PI.toFloat())
          ptsPrimary.add(
            Offset(
              cx + sin(ang * 2f + t) * rx * (0.64f + w1 * 0.52f),
              cy + cos(ang * 3f - t * 0.75f) * ry * (0.64f + w2 * 0.52f),
            )
          )
          ptsHarmonic.add(
            Offset(
              cx + sin(ang * 3f - t * 0.85f) * rx * 0.72f * (0.66f + w2 * 0.45f),
              cy + cos(ang * 4f + t * 0.65f) * ry * 0.72f * (0.66f + w1 * 0.45f),
            )
          )
        }
        val path1 = buildSmoothClosedPath(ptsPrimary.dropLast(1))
        val path2 = buildSmoothClosedPath(ptsHarmonic.dropLast(1))
        drawPath(path2, Color(0xFFA855F7).copy(0.28f), style = Stroke(11f + beat * 4f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
        drawPath(path2, Color(0xFFF472B6).copy(0.85f), style = Stroke(2.6f + beat * 1.4f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
        drawPath(path1, Color(0xFF10B981).copy(0.36f), style = Stroke(14f + beat * 6f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
        drawPath(path1, Color(0xFF34D399), style = Stroke(3.6f + beat * 2.2f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
        drawPath(path1, Color.White.copy(if (active) 0.75f else 0.25f), style = Stroke(1.3f), blendMode = BlendMode.Plus)
      }

      6 -> {
        // 7. Hexagon Grid Pro: Full-bleed reactive honeycomb matrix + radial beat wave + additive glow cores
        val cols = 10
        val rows = 7
        val hexR = min(w / (cols * 1.65f), h / (rows * 1.85f))
        var idx = 0
        val startX = cx - (cols - 1) * hexR * 0.875f
        val startY = cy - (rows - 1) * hexR * 0.78f
        val waveRadius = ((t * 1.2f) % 1.4f) * minDim * 0.65f
        for (r in 0 until rows) {
          for (c in 0 until cols) {
            val bin = idx % 64
            idx++
            val amp = (smoothSpec[bin] * sensitivity).coerceIn(0f, 1.3f)
            val x = startX + c * hexR * 1.75f + (if (r % 2 == 1) hexR * 0.875f else 0f)
            val y = startY + r * hexR * 1.56f
            val distFromCenter = hypot(x - cx, y - cy)
            val rippleBoost = (1f - (abs(distFromCenter - waveRadius) / (minDim * 0.16f)).coerceIn(0f, 1f)) * beat * 0.55f
            val e = (amp + rippleBoost).coerceIn(0f, 1.4f)
            val rScaled = hexR * (0.42f + e * 0.52f)
            val hex = Path().apply {
              for (k in 0..5) {
                val a = k * (PI.toFloat() / 3f) + PI.toFloat() / 6f
                val hx = x + cos(a) * rScaled
                val hy = y + sin(a) * rScaled
                if (k == 0) moveTo(hx, hy) else lineTo(hx, hy)
              }
              close()
            }
            val col = Color.hsv((165f + bin * 3.1f + t * 16f) % 360f, 0.88f, 1f)
            drawPath(hex, col.copy((0.18f + e * 0.45f).coerceIn(0.1f, 0.85f)), blendMode = BlendMode.Plus)
            drawPath(hex, col.copy(0.45f), style = Stroke(5.5f), blendMode = BlendMode.Plus)
            drawPath(hex, Color.White.copy((0.35f + e * 0.6f).coerceIn(0.25f, 0.98f)), style = Stroke(1.8f), blendMode = BlendMode.Plus)
          }
        }
      }

      7 -> {
        // 8. DNA Double Helix Pro: Smooth additive curved twin strands + glowing nucleotide rungs + floating bio-sparks
        val nodes = 34
        val strandPts1 = ArrayList<Offset>(nodes)
        val strandPts2 = ArrayList<Offset>(nodes)
        for (i in 0 until nodes) {
          val frac = i / (nodes - 1f)
          val x = w * 0.06f + frac * w * 0.88f
          val amp = smoothSpec[(i * 2) % 64] * sensitivity
          val phase = frac * 7.6f + t * 2.35f
          val depth1 = cos(phase)
          val depth2 = cos(phase + PI.toFloat())
          val spread = h * (0.16f + amp * 0.19f + beat * 0.04f)
          val y1 = cy + sin(phase) * spread
          val y2 = cy + sin(phase + PI.toFloat()) * spread
          strandPts1.add(Offset(x, y1))
          strandPts2.add(Offset(x, y2))

          val rungCol = Color.hsv((185f + i * 7f + t * 20f) % 360f, 0.85f, 1f)
          drawLine(rungCol.copy((0.28f + amp * 0.55f).coerceIn(0.15f, 0.9f)), Offset(x, y1), Offset(x, y2), strokeWidth = 2.6f + amp * 2.4f, blendMode = BlendMode.Plus)
          drawCircle(Color(0xFF06B6D4).copy((0.55f + depth1 * 0.35f).coerceIn(0.2f, 0.95f)), radius = (5f + amp * 9f + depth1 * 2f).coerceAtLeast(2.5f), center = Offset(x, y1), blendMode = BlendMode.Plus)
          drawCircle(Color(0xFFF43F5E).copy((0.55f + depth2 * 0.35f).coerceIn(0.2f, 0.95f)), radius = (5f + amp * 9f + depth2 * 2f).coerceAtLeast(2.5f), center = Offset(x, y2), blendMode = BlendMode.Plus)
          drawCircle(Color.White.copy(0.8f), radius = 2.2f, center = Offset(x, y1), blendMode = BlendMode.Plus)
          drawCircle(Color.White.copy(0.8f), radius = 2.2f, center = Offset(x, y2), blendMode = BlendMode.Plus)
        }
        val path1 = buildSmoothOpenPath(strandPts1)
        val path2 = buildSmoothOpenPath(strandPts2)
        drawPath(path1, Color(0xFF06B6D4).copy(0.36f), style = Stroke(12f + beat * 4f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        drawPath(path1, Color(0xFF38BDF8), style = Stroke(3.4f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        drawPath(path2, Color(0xFFF43F5E).copy(0.36f), style = Stroke(12f + beat * 4f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
        drawPath(path2, Color(0xFFFB7185), style = Stroke(3.4f, cap = StrokeCap.Round), blendMode = BlendMode.Plus)
      }

      8 -> {
        // 9. Beat Radar HUD Pro: Sweeping conic gradient sonar + neon concentric rings + locked frequency targets
        val maxR = minDim * 0.44f
        val sweepDeg = ((t * 145f) % 360f)
        rotate(degrees = sweepDeg, pivot = Offset(cx, cy)) {
          drawCircle(
            brush = Brush.sweepGradient(
              0.00f to Color.Transparent,
              0.72f to Color.Transparent,
              0.92f to Color(0xFF10B981).copy(0.22f + mid * 0.25f),
              1.00f to Color(0xFF34D399).copy(0.68f + beat * 0.25f),
              center = Offset(cx, cy),
            ),
            radius = maxR,
            center = Offset(cx, cy),
            blendMode = BlendMode.Plus,
          )
        }
        for (ring in 1..5) {
          val r = minDim * 0.084f * ring + beat * 12f
          val amp = smoothSpec[(ring * 11) % 64] * sensitivity
          drawCircle(Color(0xFF10B981).copy(0.26f + amp * 0.54f), radius = r, center = Offset(cx, cy), style = Stroke(2.6f + amp * 3.8f), blendMode = BlendMode.Plus)
        }
        val sweepAng = (sweepDeg * PI.toFloat() / 180f)
        val beamEnd = Offset(cx + cos(sweepAng) * maxR, cy + sin(sweepAng) * maxR)
        drawLine(Color(0xFF6EE7B7), Offset(cx, cy), beamEnd, strokeWidth = 4.2f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
        // Radar frequency targets with additive lock rings
        for (k in 0..7) {
          val bin = (k * 8 + 2) % 64
          val e = smoothSpec[bin] * sensitivity
          if (e > 0.14f) {
            val a = k * 0.785f + 0.35f
            val rr = maxR * (0.24f + e * 0.68f).coerceIn(0.18f, 0.96f)
            val pt = Offset(cx + cos(a) * rr, cy + sin(a) * rr)
            drawCircle(Color(0xFF34D399).copy(0.35f), radius = 12f + e * 10f, center = pt, style = Stroke(2f), blendMode = BlendMode.Plus)
            drawCircle(Color(0xFF6EE7B7).copy(e.coerceIn(0.25f, 0.98f)), radius = 4.5f + e * 6.5f, center = pt, blendMode = BlendMode.Plus)
            drawCircle(Color.White.copy(0.9f), radius = 2.2f, center = pt, blendMode = BlendMode.Plus)
          }
        }
        if (beat > 0.14f) {
          drawCircle(Color(0xFF34D399).copy((beat * 0.55f).coerceAtMost(0.8f)), radius = maxR * beat.coerceAtMost(1f), center = Offset(cx, cy), style = Stroke(5.5f), blendMode = BlendMode.Plus)
        }
      }

      9 -> {
        // 10. Prism Kaleidoscope Pro: 12-fold counter-rotating stained-glass shards + diamond additive rays
        val folds = 12
        for (f in 0 until folds) {
          val baseAng = f * (2f * PI.toFloat() / folds) + t * 0.55f
          for (layer in 1..4) {
            val amp = smoothSpec[(layer * 13) % 64] * sensitivity
            val r1 = minDim * (0.072f * layer)
            val r2 = r1 + minDim * (0.068f + amp * 0.16f)
            val shard = Path().apply {
              moveTo(cx + cos(baseAng) * r1, cy + sin(baseAng) * r1)
              lineTo(cx + cos(baseAng + 0.24f) * r2, cy + sin(baseAng + 0.24f) * r2)
              lineTo(cx + cos(baseAng - 0.24f) * r2, cy + sin(baseAng - 0.24f) * r2)
              close()
            }
            val col = Color.hsv((f * 30f + layer * 35f + t * 28f) % 360f, 0.90f, 1f)
            drawPath(shard, col.copy((0.22f + amp * 0.45f).coerceIn(0.12f, 0.85f)), blendMode = BlendMode.Plus)
            drawPath(shard, col.copy(0.45f), style = Stroke(5.5f), blendMode = BlendMode.Plus)
            drawPath(shard, Color.White.copy(0.85f), style = Stroke(1.6f), blendMode = BlendMode.Plus)
          }
        }
        drawCircle(
          brush = Brush.radialGradient(listOf(Color.White.copy(0.85f), Color(0xFFF472B6).copy(0.45f), Color.Transparent), Offset(cx, cy), minDim * 0.16f),
          radius = minDim * (0.10f + beat * 0.06f),
          center = Offset(cx, cy),
          blendMode = BlendMode.Plus,
        )
      }

      10 -> {
        // 11. Synth Horizon Pro: Segmented retro sunset + laser synth grid + glowing smoothed mountain frequency ridges
        val horizonY = h * 0.45f
        val sunR = minDim * (0.20f + bass * 0.055f)
        val sunCy = horizonY - sunR * 0.22f
        // Solar glow aura
        drawCircle(
          brush = Brush.radialGradient(listOf(Color(0xFFEC4899).copy(0.55f), Color(0xFFF97316).copy(0.25f), Color.Transparent), Offset(cx, sunCy), sunR * 1.9f),
          radius = sunR * 1.9f,
          center = Offset(cx, sunCy),
          blendMode = BlendMode.Plus,
        )
        drawCircle(
          brush = Brush.verticalGradient(listOf(Color(0xFFFDE047), Color(0xFFF97316), Color(0xFFEC4899)), sunCy - sunR, sunCy + sunR),
          radius = sunR,
          center = Offset(cx, sunCy),
        )
        // Twinkling synth sky stars
        for (st in 0 until 24) {
          val sx = ((st * 0.417f + 0.05f) % 1f) * w
          val sy = ((st * 0.293f + 0.04f) % 0.40f) * h
          drawCircle(Color.White.copy(0.35f + treble * 0.6f), radius = 1.6f + treble * 2.5f, center = Offset(sx, sy), blendMode = BlendMode.Plus)
        }
        // Perspective ground rays & rolling horizon lines
        for (g in -7..7) {
          drawLine(
            color = Color(0xFFA855F7).copy(0.42f + mid * 0.3f),
            start = Offset(cx + g * (w * 0.03f), horizonY),
            end = Offset(cx + g * (w * 0.20f), h),
            strokeWidth = 2.2f,
            blendMode = BlendMode.Plus,
          )
        }
        drawLine(Color(0xFFF472B6).copy(0.75f + beat * 0.25f), Offset(0f, horizonY), Offset(w, horizonY), strokeWidth = 3f, blendMode = BlendMode.Plus)
        for (row in 0..7) {
          val depth = (row + 1) / 8f
          val baseY = h * (0.42f + depth * 0.48f)
          val ridgePts = ArrayList<Offset>(37)
          for (i in 0..36) {
            val frac = i / 36f
            val px = frac * w
            val bin = ((frac * 63).toInt() + row * 5) % 64
            val elev = smoothSpec[bin] * sensitivity * (18f + depth * 78f)
            ridgePts.add(Offset(px, baseY - elev))
          }
          val ridgePath = buildSmoothOpenPath(ridgePts)
          val col = Color.hsv((278f - depth * 88f), 0.94f, 1f)
          drawPath(ridgePath, col.copy(0.28f), style = Stroke(8f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
          drawPath(ridgePath, col.copy(0.55f + depth * 0.45f), style = Stroke(2.6f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
        }
      }

      11 -> {
        // 12. Plasma Arcs Pro: Twin high-voltage Tesla globes + 5 additive fractal lightning arcs + beat sparks
        val orbL = Offset(w * 0.09f, cy)
        val orbR = Offset(w * 0.91f, cy)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFFA855F7), Color.Transparent), orbL, 38f + bass * 34f), radius = 38f + bass * 34f, center = orbL, blendMode = BlendMode.Plus)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color(0xFF38BDF8), Color.Transparent), orbR, 38f + treble * 34f), radius = 38f + treble * 34f, center = orbR, blendMode = BlendMode.Plus)
        val poles = 5
        for (p in 0 until poles) {
          val ySpread = h * (0.22f + p * 0.14f)
          val bolt = Path().apply {
            moveTo(orbL.x, cy)
            for (seg in 1..24) {
              val frac = seg / 25f
              val bin = (seg * 3 + p * 11) % 64
              val envelope = sin(frac * PI.toFloat())
              val jitter = (smoothSpec[bin] * sensitivity + treble * 0.58f) * sin(seg * 4.9f + t * 22f) * h * 0.24f * envelope
              val base = cy + (ySpread - cy) * envelope
              lineTo(orbL.x + frac * (orbR.x - orbL.x), base + jitter)
            }
            lineTo(orbR.x, cy)
          }
          val col = if (p % 2 == 0) Color(0xFF38BDF8) else Color(0xFFA855F7)
          drawPath(bolt, col.copy(0.38f + beat * 0.25f), style = Stroke(14f + beat * 6f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
          drawPath(bolt, col.copy(0.88f), style = Stroke(4.5f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
          drawPath(bolt, Color.White.copy(if (active) 0.95f else 0.30f), style = Stroke(2.0f, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
        }
      }

      12 -> {
        // 13. Orbital Gyroscope Pro: Tilted 3D Keplerian neon rings + luminous core star + comet-trail planets
        val bands = listOf(bass, lowMid, mid, highMid, treble)
        val colors = listOf(Color(0xFFF43F5E), Color(0xFFF59E0B), Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFF6366F1))
        drawCircle(
          brush = Brush.radialGradient(listOf(Color.White, Color(0xFFF59E0B).copy(0.6f), Color.Transparent), Offset(cx, cy), minDim * (0.14f + bass * 0.08f)),
          radius = minDim * (0.14f + bass * 0.08f),
          center = Offset(cx, cy),
          blendMode = BlendMode.Plus,
        )
        for (i in 0..4) {
          val amp = bands[i]
          val rx = minDim * (0.15f + i * 0.064f + amp * 0.055f)
          val ry = rx * (0.36f + 0.30f * cos(t * 0.7f + i))
          val tiltDeg = i * 36f + t * (14f + i * 6f) * (if (i % 2 == 0) 1f else -1f)
          rotate(degrees = tiltDeg, pivot = Offset(cx, cy)) {
            drawOval(
              color = colors[i].copy(0.32f),
              topLeft = Offset(cx - rx, cy - ry),
              size = Size(rx * 2f, ry * 2f),
              style = Stroke(width = 10f + amp * 6f),
              blendMode = BlendMode.Plus,
            )
            drawOval(
              color = colors[i].copy(0.88f),
              topLeft = Offset(cx - rx, cy - ry),
              size = Size(rx * 2f, ry * 2f),
              style = Stroke(width = 2.8f + amp * 2.2f),
              blendMode = BlendMode.Plus,
            )
            val moonAng = t * (1.5f + i * 0.35f) + i
            val mx = cx + cos(moonAng) * rx
            val my = cy + sin(moonAng) * ry
            drawCircle(colors[i].copy(0.42f), radius = 11f + amp * 10f, center = Offset(mx, my), blendMode = BlendMode.Plus)
            drawCircle(Color.White.copy(0.95f), radius = 4.2f + amp * 4f, center = Offset(mx, my), blendMode = BlendMode.Plus)
          }
        }
      }

      13 -> {
        // 14. Acoustic Ripples Pro: 4 stereo cymatic wave emitters + glowing interference mesh + harmonic waves
        val centers = listOf(
          Offset(w * 0.25f, h * 0.42f) to bass,
          Offset(w * 0.50f, h * 0.58f) to mid,
          Offset(w * 0.75f, h * 0.42f) to treble,
          Offset(w * 0.50f, h * 0.30f) to lowMid,
        )
        val palette = listOf(Color(0xFF6366F1), Color(0xFF10B981), Color(0xFF06B6D4), Color(0xFFF43F5E))
        // Interference nodal beam lines
        for (i in centers.indices) {
          val j = (i + 1) % centers.size
          drawLine(
            color = palette[i].copy(0.24f + beat * 0.35f),
            start = centers[i].first,
            end = centers[j].first,
            strokeWidth = 2.4f + beat * 2.5f,
            blendMode = BlendMode.Plus,
          )
        }
        centers.forEachIndexed { idx, (pt, energy) ->
          val col = palette[idx]
          drawCircle(col.copy(0.45f), radius = 14f + energy * 16f, center = pt, blendMode = BlendMode.Plus)
          drawCircle(Color.White.copy(0.9f), radius = 5f + energy * 6f, center = pt, blendMode = BlendMode.Plus)
          for (r in 1..5) {
            val phase = ((t * (0.58f + energy * 0.85f) + r * 0.20f) % 1f)
            val rad = phase * minDim * 0.42f
            drawCircle(col.copy(((1f - phase) * (0.35f + energy * 0.55f)).coerceIn(0f, 0.9f)), radius = rad, center = pt, style = Stroke(3.2f + beat * 2.4f), blendMode = BlendMode.Plus)
          }
        }
      }

      else -> {
        // 15. Starburst Mandala Pro: 3-tier counter-rotating luminous sacred lotus + radial filigree + supernova heart
        val petals = 16
        for (i in 0 until petals) {
          val ang = i * (2f * PI.toFloat() / petals) + t * 0.35f
          val amp = smoothSpec[(i * 4) % 64] * sensitivity
          val len = minDim * (0.19f + amp * 0.28f + beat * 0.08f)
          val tip = Offset(cx + cos(ang) * len, cy + sin(ang) * len)
          val left = Offset(cx + cos(ang - 0.17f) * (len * 0.56f), cy + sin(ang - 0.17f) * (len * 0.56f))
          val right = Offset(cx + cos(ang + 0.17f) * (len * 0.56f), cy + sin(ang + 0.17f) * (len * 0.56f))
          val path = Path().apply {
            moveTo(cx, cy)
            lineTo(left.x, left.y)
            lineTo(tip.x, tip.y)
            lineTo(right.x, right.y)
            close()
          }
          val col = Color.hsv((i * 22.5f + t * 18f) % 360f, 0.90f, 1f)
          drawPath(path, col.copy((0.20f + amp * 0.45f).coerceIn(0.1f, 0.85f)), blendMode = BlendMode.Plus)
          drawPath(path, col.copy(0.45f), style = Stroke(6f), blendMode = BlendMode.Plus)
          drawPath(path, Color.White.copy(0.85f), style = Stroke(1.6f), blendMode = BlendMode.Plus)
        }
        // Counter-rotating 12-petal inner lotus
        for (j in 0 until 12) {
          val ang = j * (2f * PI.toFloat() / 12f) - t * 0.55f
          val amp = smoothSpec[(j * 5) % 64] * sensitivity
          val innerLen = minDim * (0.11f + amp * 0.15f + beat * 0.06f)
          val tip = Offset(cx + cos(ang) * innerLen, cy + sin(ang) * innerLen)
          val pCol = Color.hsv((190f + j * 30f - t * 24f) % 360f, 0.85f, 1f)
          drawLine(pCol.copy(0.55f), Offset(cx, cy), tip, strokeWidth = 6f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
          drawLine(Color.White.copy(0.90f), Offset(cx, cy), tip, strokeWidth = 2.2f, cap = StrokeCap.Round, blendMode = BlendMode.Plus)
          drawCircle(pCol.copy(0.8f), radius = 3.5f + treble * 3f, center = tip, blendMode = BlendMode.Plus)
        }
        drawCircle(
          brush = Brush.radialGradient(listOf(Color.White.copy(0.9f), Color(0xFF38BDF8).copy(0.45f), Color.Transparent), Offset(cx, cy), minDim * 0.12f),
          radius = minDim * (0.08f + bass * 0.05f),
          center = Offset(cx, cy),
          blendMode = BlendMode.Plus,
        )
      }
    }
    }

    // Vizz.fm signature pulsing center Album Artwork / Vinyl disc with glass specular sheen for Circular Wave (Scene 1)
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
            .border(2.dp, Color.White.copy(alpha = 0.65f), CircleShape),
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
        // Subtle glossy vinyl specular reflection
        Box(
          modifier =
            Modifier.fillMaxSize().background(
              Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.18f), Color.Transparent, Color.White.copy(alpha = 0.06f))
              )
            )
        )
      }
    }
  }
}

private fun buildSmoothClosedPath(pts: List<Offset>): Path {
  val path = Path()
  if (pts.size < 3) return path
  val n = pts.size
  val lastMidX = (pts[n - 1].x + pts[0].x) * 0.5f
  val lastMidY = (pts[n - 1].y + pts[0].y) * 0.5f
  path.moveTo(lastMidX, lastMidY)
  for (i in 0 until n) {
    val cur = pts[i]
    val next = pts[(i + 1) % n]
    val midX = (cur.x + next.x) * 0.5f
    val midY = (cur.y + next.y) * 0.5f
    path.quadraticTo(cur.x, cur.y, midX, midY)
  }
  path.close()
  return path
}

private fun buildSmoothOpenPath(pts: List<Offset>): Path {
  val path = Path()
  if (pts.isEmpty()) return path
  path.moveTo(pts[0].x, pts[0].y)
  for (i in 1 until pts.size - 1) {
    val cur = pts[i]
    val next = pts[i + 1]
    val midX = (cur.x + next.x) * 0.5f
    val midY = (cur.y + next.y) * 0.5f
    path.quadraticTo(cur.x, cur.y, midX, midY)
  }
  path.lineTo(pts.last().x, pts.last().y)
  return path
}
