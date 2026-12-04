package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

enum class MmsRoute(val label: String, val icon: ImageVector) {
  HOME("Home", Icons.Rounded.Home),
  NOW_PLAYING("Now Playing", Icons.Rounded.MusicNote),
  VISUALIZER("Visualizer", Icons.Rounded.GraphicEq),
  EQUALIZER("Equalizer", Icons.Rounded.Equalizer),
  SOUND_ENV("Dolby / FX", Icons.Rounded.SpatialAudio),
  OFFLINE_MUSIC("Offline Music", Icons.Rounded.LibraryMusic),
  ONLINE_MUSIC("Online Music", Icons.Rounded.Public),
  MOVIES("Movies", Icons.Rounded.Movie),
  EBOOKS("eBooks", Icons.Rounded.AutoStories),
  AUDIOBOOKS("Audiobooks", Icons.Rounded.Headphones),
  HANDS_FREE("Hands-Free", Icons.Rounded.Lock),
  SETTINGS("Settings", Icons.Rounded.Settings),
}

/**
 * In-app MMS Navigation Bubble (requires zero overlay permission).
 * Draggable anywhere inside the MMS viewport and opens a quick shortcut launcher.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MmsNavigationBubble(
  currentRoute: String,
  onNavigate: (MmsRoute) -> Unit,
  onOpenJuno: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var expanded by remember { mutableStateOf(false) }
  var offsetX by remember { mutableFloatStateOf(0f) }
  var offsetY by remember { mutableFloatStateOf(0f) }

  Box(modifier = modifier.fillMaxSize()) {
    AnimatedVisibility(
      visible = expanded,
      enter = fadeIn() + scaleIn(initialScale = 0.88f),
      exit = fadeOut() + scaleOut(targetScale = 0.88f),
      modifier = Modifier.align(Alignment.Center),
    ) {
      Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 12.dp,
        modifier =
          Modifier.padding(20.dp)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(28.dp)),
      ) {
        Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = "m²s Quick Jump",
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Surface(
              shape = CircleShape,
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.size(36.dp).clickable { expanded = false },
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, contentDescription = "Close bubble menu", modifier = Modifier.size(18.dp))
              }
            }
          }
          Spacer(modifier = Modifier.height(10.dp))
          Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
            modifier =
              Modifier.padding(bottom = 12.dp)
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                .clickable {
                  expanded = false
                  onOpenJuno()
                }
                .testTag("bubble_open_juno"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.Mic, contentDescription = "Hey Juno", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Hey Juno Voice Assistant", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            }
          }
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = 3,
          ) {
            MmsRoute.entries.forEach { dest ->
              val selected = currentRoute.equals(dest.name, ignoreCase = true)
              Surface(
                shape = RoundedCornerShape(16.dp),
                color =
                  if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                  else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier =
                  Modifier.width(98.dp)
                    .clickable {
                      expanded = false
                      onNavigate(dest)
                    }
                    .padding(vertical = 2.dp),
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                  Icon(
                    imageVector = dest.icon,
                    contentDescription = dest.label,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                  )
                  Spacer(modifier = Modifier.height(5.dp))
                  Text(
                    text = dest.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Floating Draggable Bubble Anchor
    Box(
      modifier =
        Modifier.align(Alignment.BottomEnd)
          .padding(end = 16.dp, bottom = 148.dp)
          .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
          .size(54.dp)
          .shadow(10.dp, CircleShape)
          .clip(CircleShape)
          .background(
            Brush.linearGradient(
              listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
            )
          )
          .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
          .pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
              change.consume()
              offsetX = (offsetX + dragAmount.x).coerceIn(-680f, 32f)
              offsetY = (offsetY + dragAmount.y).coerceIn(-1100f, 80f)
            }
          }
          .clickable { expanded = !expanded }
          .testTag("mms_navigation_bubble"),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = "m²s",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
        color = Color.White,
      )
    }
  }
}
