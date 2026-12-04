package com.example.ui.components

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class ScenicSceneMeta(
  val index: Int,
  val name: String,
  val contextTag: String,
  val gifAssetName: String,
)

val SCENIC_SCENES = listOf(
  ScenicSceneMeta(0, "Morning Sunrise", "Morning (5–8 AM) • Clear", "scene_00.gif"),
  ScenicSceneMeta(1, "Ocean Breeze", "Noon (12–3 PM) • Bright Sky", "scene_01.gif"),
  ScenicSceneMeta(2, "Golden Sunset", "Evening (4–6 PM) • Sunset", "scene_02.gif"),
  ScenicSceneMeta(3, "Midnight Galaxy", "Night (7–9 PM) • Starfield", "scene_03.gif"),
  ScenicSceneMeta(4, "Monsoon Rain", "Weather • Rainy", "scene_04.gif"),
  ScenicSceneMeta(5, "Arctic Aurora", "Late Night (10 PM–4 AM) • Aurora", "scene_05.gif"),
  ScenicSceneMeta(6, "Cyberpunk Grid", "Neon • Synthwave", "scene_06.gif"),
  ScenicSceneMeta(7, "Forest Fireflies", "Twilight • Woods", "scene_07.gif"),
  ScenicSceneMeta(8, "Sakura Breeze", "Late Morning / Windy", "scene_08.gif"),
  ScenicSceneMeta(9, "Cold Snowfall", "Weather • Cold / Snow", "scene_09.gif"),
  ScenicSceneMeta(10, "Desert Crescent", "Dunes • Warm Night", "scene_10.gif"),
  ScenicSceneMeta(11, "Deep Abyss", "Ocean • Caustics", "scene_11.gif"),
  ScenicSceneMeta(12, "Volcanic Ember", "Thermal • Sparks", "scene_12.gif"),
  ScenicSceneMeta(13, "Thunderstorm", "Weather • Storm", "scene_13.gif"),
  ScenicSceneMeta(14, "Prism Crystal", "Weather • Cloudy / Haze", "scene_14.gif"),
)

fun resolveAutoScenicIndex(
  weatherCondition: String,
  hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
  isDay: Boolean? = null,
): Int {
  // Explicit astronomical night override when location weather says sun is down
  if (isDay == false) {
    return when {
      weatherCondition.equals("Rainy", true) -> 4
      weatherCondition.equals("Storm", true) -> 13
      weatherCondition.equals("Cold", true) ||
        weatherCondition.equals("Snow", true) ||
        weatherCondition.equals("Winter", true) -> 9
      weatherCondition.equals("Freezing", true) ||
        weatherCondition.equals("Aurora", true) -> 5
      weatherCondition.equals("Hot", true) ||
        weatherCondition.equals("Summer", true) -> 10 // Warm Desert Crescent Night
      hourOfDay in 17..21 -> 3 // Night Starfield Galaxy GIF
      else -> 7 // Late Night Forest Fireflies GIF
    }
  }

  return when {
    weatherCondition.equals("Rainy", true) -> 4
    weatherCondition.equals("Storm", true) -> 13
    weatherCondition.equals("Cold", true) ||
      weatherCondition.equals("Snow", true) ||
      weatherCondition.equals("Winter", true) -> 9
    weatherCondition.equals("Freezing", true) ||
      weatherCondition.equals("Aurora", true) -> 5
    weatherCondition.equals("Windy", true) -> 8
    weatherCondition.equals("Cloudy", true) -> 14
    weatherCondition.equals("Hot", true) ||
      weatherCondition.equals("Summer", true) ||
      weatherCondition.equals("Sunny", true) -> {
      when (hourOfDay) {
        in 6..10 -> 0  // Hot Summer Sunrise
        in 11..15 -> 1 // Bright Sunlit Ocean Breeze
        in 16..18 -> 2 // Warm Golden Sunset
        else -> 10     // Warm Desert Crescent Night
      }
    }
    hourOfDay in 6..8 -> 0 // Early Morning Sunrise GIF
    hourOfDay in 9..11 -> 8 // Late Morning Sakura Breeze GIF
    hourOfDay in 12..15 -> 1 // Afternoon Ocean Breeze GIF
    hourOfDay in 16..18 -> 2 // Evening Golden Sunset GIF
    hourOfDay in 19..21 -> 3 // Night Starfield Galaxy GIF
    else -> 7 // Late Night Forest Fireflies GIF
  }
}

fun resolveTimeOfDayPeriod(
  hourOfDay: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY),
  isDay: Boolean? = null,
): String {
  if (isDay == false) {
    return if (hourOfDay in 17..21) "Night" else "Late Night"
  }
  return when (hourOfDay) {
    in 6..8 -> "Morning"
    in 9..11 -> "Forenoon"
    in 12..15 -> "Afternoon"
    in 16..18 -> "Evening"
    in 19..21 -> "Night"
    else -> "Late Night"
  }
}

fun buildGifImageLoader(context: Context): ImageLoader {
  return ImageLoader.Builder(context.applicationContext)
    .components {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        add(ImageDecoderDecoder.Factory())
      } else {
        add(GifDecoder.Factory())
      }
    }
    .build()
}

@Composable
fun rememberGifImageLoader(): ImageLoader {
  val context = LocalContext.current
  return remember(context) { buildGifImageLoader(context) }
}

/**
 * Displays one of the 15 bundled animated GIF scenes (time & weather adaptive),
 * with a procedural vector fallback underneath and static fallback when animation is disabled.
 */
@Composable
fun ScenicBackgroundCanvas(
  sceneIndex: Int,
  animated: Boolean,
  modifier: Modifier = Modifier,
) {
  val safeIndex = ((sceneIndex % 15) + 15) % 15
  val scene = SCENIC_SCENES[safeIndex]
  val context = LocalContext.current
  val gifLoader = rememberGifImageLoader()

  if (animated) {
    val assetUri = "file:///android_asset/scenic_gifs/${scene.gifAssetName}"
    AsyncImage(
      model = remember(assetUri) {
        ImageRequest.Builder(context)
          .data(assetUri)
          .crossfade(true)
          .build()
      },
      imageLoader = gifLoader,
      contentDescription = "${scene.name} animated background",
      contentScale = ContentScale.Crop,
      modifier = modifier.fillMaxSize(),
    )
  } else {
    StaticScenicVectorBackdrop(safeIndex = safeIndex, modifier = modifier)
  }
}

@Composable
fun ScenicGifThumbnail(
  sceneIndex: Int,
  modifier: Modifier = Modifier,
) {
  val safeIndex = ((sceneIndex % 15) + 15) % 15
  val scene = SCENIC_SCENES[safeIndex]
  val context = LocalContext.current
  val gifLoader = rememberGifImageLoader()
  AsyncImage(
    model = ImageRequest.Builder(context)
      .data("file:///android_asset/scenic_gifs/${scene.gifAssetName}")
      .build(),
    imageLoader = gifLoader,
    contentDescription = scene.name,
    contentScale = ContentScale.Crop,
    modifier = modifier,
  )
}

@Composable
private fun StaticScenicVectorBackdrop(
  safeIndex: Int,
  modifier: Modifier = Modifier,
) {
  var timeSec by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(safeIndex) {
    withFrameNanos { timeSec = 0f }
  }

  Canvas(modifier = modifier.fillMaxSize()) {
    val w = size.width
    val h = size.height
    val t = timeSec

    when (safeIndex) {
      0 -> {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0F172A), Color(0xFF4C1D95), Color(0xFFF59E0B), Color(0xFFFDE68A))))
        drawCircle(
          brush = Brush.radialGradient(listOf(Color(0xFFFFFBEB), Color(0xFFF59E0B).copy(0.45f), Color.Transparent), Offset(w * 0.5f, h * 0.44f), w * 0.45f),
          radius = w * 0.45f,
          center = Offset(w * 0.5f, h * 0.44f),
        )
        drawMountainLayer(w, h, 0.58f, 0.07f, 0f, Color(0xFF1E1B4B).copy(0.7f))
        drawMountainLayer(w, h, 0.72f, 0.05f, 2f, Color(0xFF090D16).copy(0.9f))
      }
      1 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF0284C7), Color(0xFF0369A1), Color(0xFF0F172A))))
      2 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF1E1B4B), Color(0xFF9F1239), Color(0xFFEA580C), Color(0xFF111827))))
      3 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF020617), Color(0xFF0F172A), Color(0xFF1E1B4B))))
      4 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1120), Color(0xFF1E293B), Color(0xFF0F172A))))
      5 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF020617), Color(0xFF064E3B).copy(0.55f), Color(0xFF090D16))))
      6 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF090518), Color(0xFF311042), Color(0xFF0F172A))))
      7 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF022C22), Color(0xFF064E3B), Color(0xFF070B14))))
      8 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF1E1B4B), Color(0xFF4A1D4B), Color(0xFF0F172A))))
      9 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF0F172A), Color(0xFF1E3A5F), Color(0xFF0B1120))))
      10 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF1C1917), Color(0xFF7C2D12), Color(0xFF451A03))))
      11 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF083344), Color(0xFF0E7490).copy(0.5f), Color(0xFF020617))))
      12 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF09090B), Color(0xFF450A0A), Color(0xFF7F1D1D).copy(0.6f))))
      13 -> drawRect(Brush.verticalGradient(listOf(Color(0xFF020617), Color(0xFF1E293B), Color(0xFF090D16))))
      else -> {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF090D16), Color(0xFF1E1B4B), Color(0xFF0F172A))))
        val cx = w * 0.5f
        val cy = h * 0.42f
        val colors = listOf(Color(0xFF6366F1), Color(0xFF06B6D4), Color(0xFFA855F7), Color(0xFF10B981))
        for (i in 0..5) {
          val ang = t * 0.25f + i * (PI.toFloat() / 3f)
          val p1 = Offset(cx + cos(ang) * w * 0.42f, cy + sin(ang) * w * 0.42f)
          val p2 = Offset(cx + cos(ang + 0.7f) * w * 0.28f, cy + sin(ang + 0.7f) * w * 0.28f)
          val tri = Path().apply {
            moveTo(cx, cy)
            lineTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            close()
          }
          drawPath(tri, colors[i % colors.size].copy(alpha = 0.14f))
          drawPath(tri, colors[i % colors.size].copy(alpha = 0.25f), style = Stroke(1.2f))
        }
      }
    }
  }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMountainLayer(
  w: Float,
  h: Float,
  baseFraction: Float,
  ampFraction: Float,
  phase: Float,
  color: Color,
) {
  val path = Path().apply {
    moveTo(0f, h)
    lineTo(0f, h * baseFraction)
    for (i in 0..24) {
      val x = (i / 24f) * w
      val y = h * baseFraction + sin(i * 0.55f + phase) * (h * ampFraction) + cos(i * 1.1f) * (h * ampFraction * 0.4f)
      lineTo(x, y)
    }
    lineTo(w, h)
    close()
  }
  drawPath(path, color)
}
