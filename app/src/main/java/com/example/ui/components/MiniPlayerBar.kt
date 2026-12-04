package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import coil.compose.AsyncImage
import com.example.media.PlaybackUiState
import com.example.tts.StoryVoiceState
import com.example.ui.theme.RoyalGold

@Composable
fun MiniPlayerBar(
  playbackState: PlaybackUiState,
  storyVoiceState: StoryVoiceState,
  onOpenMusicPlayer: () -> Unit,
  onOpenVisualizer: () -> Unit,
  onToggleMusicPlayPause: () -> Unit,
  onNextTrack: () -> Unit,
  onToggleStoryVoice: () -> Unit,
  onStopStoryVoice: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    // Active Story Voice Banner (when narrating in background)
    if (storyVoiceState.isSpeaking || storyVoiceState.isPaused) {
      Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f),
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            Icons.Rounded.AutoStories,
            contentDescription = "Story Voice",
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(20.dp),
          )
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Story Voice: ${storyVoiceState.bookTitle}",
              style = MaterialTheme.typography.labelMedium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${storyVoiceState.chapterTitle} • Para ${storyVoiceState.currentParagraphIndex + 1}/${storyVoiceState.paragraphs.size.coerceAtLeast(1)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          IconButton(onClick = onToggleStoryVoice) {
            Icon(
              imageVector = if (storyVoiceState.isSpeaking) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = "Toggle Story Voice",
            )
          }
          IconButton(onClick = onStopStoryVoice) {
            Icon(Icons.Rounded.Stop, contentDescription = "Stop Story Voice")
          }
        }
      }
    }

    // Active Music Mini Player
    val track = playbackState.currentTrack
    if (track != null) {
      Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 8.dp,
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 12.dp)
            .border(
              width = 1.dp,
              brush = Brush.horizontalGradient(listOf(RoyalGold.copy(alpha = 0.55f), MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f))),
              shape = RoundedCornerShape(18.dp),
            )
            .clickable { onOpenMusicPlayer() },
      ) {
        Column {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(44.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .background(MaterialTheme.colorScheme.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              if (track.artworkUri != null) {
                AsyncImage(
                  model = track.artworkUri,
                  contentDescription = track.title,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.size(44.dp),
                )
              } else {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = track.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            IconButton(onClick = onOpenVisualizer) {
              Icon(
                Icons.Rounded.GraphicEq,
                contentDescription = "Open Visualizer",
                tint = MaterialTheme.colorScheme.secondary,
              )
            }
            Surface(
              shape = CircleShape,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(38.dp).clickable { onToggleMusicPlayPause() },
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription = "Play or Pause",
                  tint = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            IconButton(onClick = onNextTrack) {
              Icon(Icons.Rounded.SkipNext, contentDescription = "Next Track")
            }
          }
          val progress =
            if (playbackState.durationMs > 0) {
              (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
          LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(2.5.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
          )
        }
      }
    }
  }
}
