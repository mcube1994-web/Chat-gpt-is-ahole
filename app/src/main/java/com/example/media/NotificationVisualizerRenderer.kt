package com.example.media

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.example.audio.FftSnapshot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders pure, high-contrast Royal Gold & Cyber Neon FFT spectrum + waveform Bitmaps
 * directly for Android Notifications and Lock Screen media controls — zero album art.
 */
object NotificationVisualizerRenderer {
  private val peakCapsWide = FloatArray(28)
  private val peakCapsSquare = FloatArray(20)

  fun renderWideBanner(
    snapshot: FftSnapshot,
    isPlaying: Boolean,
    phase: Float,
    width: Int = 840,
    height: Int = 260,
  ): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // 1. Deep Obsidian Royal Backdrop (no album art)
    canvas.drawColor(Color.rgb(6, 8, 17))

    val beatBoost = if (snapshot.isBeat) 0.35f else 0f
    val haloRadius = width * (0.42f + snapshot.bass * 0.16f + beatBoost * 0.08f)
    val haloPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader =
          RadialGradient(
            width * 0.5f,
            height * 0.55f,
            haloRadius.coerceAtLeast(32f),
            intArrayOf(
              Color.argb((72 + (snapshot.bass * 95).toInt()).coerceIn(40, 175), 245, 196, 81),
              Color.argb((42 + (snapshot.mid * 55).toInt()).coerceIn(20, 110), 6, 182, 212),
              Color.argb(0, 6, 8, 17),
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
          )
      }
    canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), haloPaint)

    // 2. Subtle Horizon Grid Lines
    val gridPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(38, 245, 196, 81)
        strokeWidth = 1.5f
      }
    for (i in 1..3) {
      val y = height * (i / 4f)
      canvas.drawLine(24f, y, width - 24f, y, gridPaint)
    }

    // 3. 28-Band FFT Spectrum Bars + Peak Caps
    val barCount = 28
    val padX = 28f
    val padBottom = 26f
    val maxBarHeight = height - 66f
    val usableW = width - padX * 2f
    val slotW = usableW / barCount
    val barW = slotW * 0.64f
    val spectrum = snapshot.spectrum

    val barPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader =
          LinearGradient(
            0f,
            height - padBottom,
            0f,
            height - padBottom - maxBarHeight,
            intArrayOf(
              Color.rgb(6, 182, 212),
              Color.rgb(245, 196, 81),
              Color.rgb(244, 63, 94),
            ),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
          )
      }
    val peakPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(253, 230, 138)
      }

    for (i in 0 until barCount) {
      val specIdx = ((i.toFloat() / barCount) * (spectrum.size - 1)).toInt().coerceIn(0, spectrum.lastIndex)
      val raw = spectrum.getOrNull(specIdx) ?: 0f
      val idleFloor =
        if (isPlaying) {
          0.12f + 0.08f * abs(sin(phase + i * 0.42f))
        } else {
          0.05f
        }
      val level = maxOf(raw * (1.15f + snapshot.bass * 0.35f), idleFloor).coerceIn(0.04f, 1f)
      if (level >= peakCapsWide[i]) {
        peakCapsWide[i] = level
      } else {
        peakCapsWide[i] = (peakCapsWide[i] - 0.06f).coerceAtLeast(level)
      }

      val left = padX + i * slotW + (slotW - barW) * 0.5f
      val barH = level * maxBarHeight
      val top = (height - padBottom - barH).coerceAtLeast(24f)
      val rect = RectF(left, top, left + barW, height - padBottom)
      canvas.drawRoundRect(rect, barW * 0.42f, barW * 0.42f, barPaint)

      val capY = (height - padBottom - peakCapsWide[i] * maxBarHeight - 6f).coerceAtLeast(20f)
      canvas.drawRoundRect(RectF(left, capY, left + barW, capY + 3.5f), 2f, 2f, peakPaint)
    }

    // 4. Glowing Dual Waveform Ribbon across middle
    val wave = snapshot.waveform
    val wavePath = Path()
    val midY = height * 0.48f
    val amp = height * (0.14f + snapshot.treble * 0.16f + snapshot.mid * 0.12f)
    val pts = 72
    for (p in 0 until pts) {
      val frac = p.toFloat() / (pts - 1)
      val x = padX + frac * usableW
      val wIdx = (frac * (wave.size - 1)).toInt().coerceIn(0, wave.lastIndex)
      val sample = wave.getOrNull(wIdx) ?: 0f
      val fallbackWave = if (isPlaying) sin(phase * 1.4f + frac * PI.toFloat() * 4f) * 0.22f else 0f
      val y = midY + (sample + fallbackWave) * amp
      if (p == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
    }
    val waveGlowPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f
        color = Color.argb(110, 34, 211, 238)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
      }
    val waveCorePaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.6f
        color = Color.rgb(253, 230, 138)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
      }
    canvas.drawPath(wavePath, waveGlowPaint)
    canvas.drawPath(wavePath, waveCorePaint)

    // 5. Minimal Royal Gold Telemetry Tag (no album art)
    val badgePaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(245, 196, 81)
        textSize = 20f
        isFakeBoldText = true
      }
    val statusText =
      if (snapshot.isBeat) "m2s LIVE • BEAT IMPACT • 360° AI EQ"
      else if (isPlaying) "m2s LIVE • 2048-PT FFT • 360° AI EQ"
      else "m2s AUDIO VISUALIZER • PAUSED"
    canvas.drawText(statusText, 28f, 30f, badgePaint)

    return bmp
  }

  fun renderSquareBadge(
    snapshot: FftSnapshot,
    isPlaying: Boolean,
    phase: Float,
    size: Int = 360,
  ): Bitmap {
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.rgb(6, 8, 17))

    val cx = size * 0.5f
    val cy = size * 0.5f
    val pulseR = size * (0.24f + snapshot.bass * 0.11f + if (snapshot.isBeat) 0.04f else 0f)

    // Outer Royal Glow
    val glow =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader =
          RadialGradient(
            cx,
            cy,
            size * 0.5f,
            intArrayOf(
              Color.argb(120, 245, 196, 81),
              Color.argb(55, 6, 182, 212),
              Color.argb(0, 6, 8, 17),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
          )
      }
    canvas.drawCircle(cx, cy, size * 0.48f, glow)

    // Radial 20-Band Circular Spectrum Ring (pure visualizer, zero album art)
    val barCount = 20
    val spectrum = snapshot.spectrum
    val rayPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = size * 0.028f
        strokeCap = Paint.Cap.ROUND
      }

    for (i in 0 until barCount) {
      val specIdx = ((i.toFloat() / barCount) * (spectrum.size - 1)).toInt().coerceIn(0, spectrum.lastIndex)
      val raw = spectrum.getOrNull(specIdx) ?: 0f
      val idleFloor = if (isPlaying) 0.16f + 0.09f * abs(cos(phase + i * 0.5f)) else 0.06f
      val level = maxOf(raw * 1.2f, idleFloor).coerceIn(0.05f, 1f)
      peakCapsSquare[i] = maxOf(level, (peakCapsSquare[i] - 0.05f).coerceAtLeast(0.05f))

      val angle = (i.toFloat() / barCount) * (2f * PI.toFloat()) - PI.toFloat() * 0.5f
      val rStart = pulseR
      val rEnd = rStart + level * size * 0.19f
      rayPaint.color =
        when {
          i % 3 == 0 -> Color.rgb(245, 196, 81)
          i % 3 == 1 -> Color.rgb(6, 182, 212)
          else -> Color.rgb(244, 63, 94)
        }
      canvas.drawLine(
        cx + cos(angle) * rStart,
        cy + sin(angle) * rStart,
        cx + cos(angle) * rEnd,
        cy + sin(angle) * rEnd,
        rayPaint,
      )
    }

    // Center Royal Crest Ring
    val ringPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.rgb(245, 196, 81)
      }
    canvas.drawCircle(cx, cy, pulseR * 0.85f, ringPaint)

    val textPaint =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(253, 230, 138)
        textSize = size * 0.11f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
      }
    canvas.drawText("LIVE", cx, cy + textPaint.textSize * 0.34f, textPaint)

    return bmp
  }
}
