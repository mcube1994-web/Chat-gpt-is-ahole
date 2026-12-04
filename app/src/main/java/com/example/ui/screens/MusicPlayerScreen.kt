package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.example.audio.FftSnapshot
import com.example.audio.ShuffleMode
import com.example.data.local.PlaylistEntity
import com.example.data.local.TrackEntity
import com.example.media.PlaybackUiState
import com.example.ui.components.JsonPlayDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerScreen(
  playbackState: PlaybackUiState,
  fftSnapshot: FftSnapshot,
  playlists: List<PlaylistEntity>,
  aiSuggestedTracks: List<TrackEntity> = emptyList(),
  onBack: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onNext: () -> Unit,
  onPrevious: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onToggleShuffle: () -> Unit,
  onSelectShuffleMode: (ShuffleMode) -> Unit = {},
  onCycleRepeat: () -> Unit,
  onToggleFavorite: (TrackEntity) -> Unit,
  onPlayQueueIndex: (Int) -> Unit,
  onPlaySuggestedTrack: (List<TrackEntity>, Int) -> Unit = { _, _ -> },
  onAddTrackToPlaylist: (Long, String, TrackEntity) -> Unit,
  onCreatePlaylistAndAdd: (String, TrackEntity?) -> Unit,
  onOpenVisualizer: () -> Unit,
  onOpenEqualizer: () -> Unit,
  onOpenHandsFree: () -> Unit = {},
  onPlayJson: (String, Boolean) -> String? = { _, _ -> null },
  modifier: Modifier = Modifier,
) {
  val track = playbackState.currentTrack
  var showQueueSheet by remember { mutableStateOf(false) }
  var showLyricsDialog by remember { mutableStateOf(false) }
  var showPlaylistDialog by remember { mutableStateOf(false) }
  var showJsonDialog by remember { mutableStateOf(false) }
  var newPlaylistName by remember { mutableStateOf("") }

  // Dynamic theme tint pulsing subtly with track bass energy
  val dynamicHue = ((track?.title?.hashCode() ?: 220) and 0x7FFFFFFF) % 360
  val tintColor = Color.hsv(dynamicHue.toFloat(), 0.65f, 0.45f + fftSnapshot.bass * 0.25f)

  Box(
    modifier =
      modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            listOf(tintColor.copy(alpha = 0.62f), Color(0xFF070B14).copy(alpha = 0.94f))
          )
        )
  ) {
    Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // Top Bar
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
          Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.75f))
          Text(
            text = track?.album?.ifBlank { "m²s Studio" } ?: "No Track Selected",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(onClick = onOpenHandsFree, modifier = Modifier.testTag("player_open_handsfree")) {
          Icon(Icons.Rounded.Lock, contentDescription = "Hands-Free Lock Mode", tint = Color.White)
        }
        IconButton(onClick = onOpenVisualizer, modifier = Modifier.testTag("player_open_visualizer")) {
          Icon(Icons.Rounded.GraphicEq, contentDescription = "Open Visualizer", tint = Color.White)
        }
      }

      // Artwork Card
      Box(
        modifier =
          Modifier.fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center,
      ) {
        if (track?.artworkUri != null) {
          AsyncImage(
            model = track.artworkUri,
            contentDescription = track.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.White.copy(0.6f), modifier = Modifier.size(90.dp))
        }
        // Audio Output Chip
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = Color.Black.copy(alpha = 0.58f),
          modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
        ) {
          Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Speaker, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(playbackState.audioOutputLabel, style = MaterialTheme.typography.labelSmall, color = Color.White)
          }
        }
      }

      // Song Metadata + Action Icons
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = track?.title ?: "Select a song from Online or Offline Music",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = track?.artist ?: "m²s Audio Engine",
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (track != null) {
          IconButton(onClick = { onToggleFavorite(track) }) {
            Icon(
              imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
              contentDescription = "Favorite",
              tint = if (track.isFavorite) Color(0xFFF43F5E) else Color.White,
            )
          }
          IconButton(onClick = { showPlaylistDialog = true }) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to Playlist", tint = Color.White)
          }
        }
      }

      // Up Next Pre-Buffered Ready Status + Dual Shuffle Mode Chips
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        playbackState.nextReadyTrack?.let { upcoming ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.White.copy(alpha = 0.08f),
            modifier = Modifier.fillMaxWidth().testTag("player_up_next_ready"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = if (playbackState.isNextTrackPrebuffered) Color(0xFF10B981) else Color(0xFFF59E0B),
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "Up Next: ${upcoming.title}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = if (playbackState.isNextTrackPrebuffered) "Ready • Instant" else "Pre-buffering...",
                style = MaterialTheme.typography.labelSmall,
                color = if (playbackState.isNextTrackPrebuffered) Color(0xFF34D399) else Color(0xFFFBBF24),
              )
            }
          }
        }

        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          contentPadding = PaddingValues(horizontal = 2.dp),
          modifier = Modifier.fillMaxWidth().testTag("player_shuffle_modes"),
        ) {
          items(ShuffleMode.entries) { mode ->
            val selected = playbackState.shuffleMode == mode
            FilterChip(
              selected = selected,
              onClick = { onSelectShuffleMode(mode) },
              leadingIcon =
                if (mode == ShuffleMode.AI_SMART) {
                  { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp)) }
                } else if (mode == ShuffleMode.NORMAL) {
                  { Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(15.dp)) }
                } else null,
              label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = Color(0xFF06B6D4).copy(alpha = 0.28f),
                  selectedLabelColor = Color.White,
                  selectedLeadingIconColor = Color(0xFF38BDF8),
                  labelColor = Color.White.copy(alpha = 0.78f),
                ),
            )
          }
        }
      }

      // Seek Bar & Time
      Column {
        val dur = playbackState.durationMs.coerceAtLeast(1L)
        val pos = playbackState.positionMs.coerceIn(0L, dur)
        Slider(
          value = pos.toFloat() / dur.toFloat(),
          onValueChange = { frac -> onSeekTo((frac * dur).toLong()) },
          modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(formatDurationMs(pos), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.8f))
          Text(formatDurationMs(dur), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.8f))
        }
      }

      // Transport Controls
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onToggleShuffle, modifier = Modifier.testTag("player_shuffle_btn")) {
          Icon(
            imageVector = if (playbackState.shuffleMode == ShuffleMode.AI_SMART) Icons.Rounded.AutoAwesome else Icons.Rounded.Shuffle,
            contentDescription = "Cycle Shuffle (${playbackState.shuffleMode.label})",
            tint = if (playbackState.shuffleMode != ShuffleMode.OFF) MaterialTheme.colorScheme.secondary else Color.White.copy(0.65f),
          )
        }
        IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) {
          Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
        }
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(68.dp).clickable { onTogglePlayPause() }.testTag("player_play_pause"),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
              contentDescription = "Play or Pause",
              tint = Color.White,
              modifier = Modifier.size(36.dp),
            )
          }
        }
        IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
          Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
        }
        IconButton(onClick = onCycleRepeat) {
          Icon(
            imageVector = if (playbackState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            contentDescription = "Repeat",
            tint = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.secondary else Color.White.copy(0.65f),
          )
        }
      }

      // Bottom Utility Row
      Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
      ) {
        TextButton(onClick = onOpenEqualizer) {
          Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = Color.White)
          Spacer(Modifier.width(6.dp))
          Text("Dolby / EQ", color = Color.White)
        }
        TextButton(onClick = { showLyricsDialog = true }) {
          Icon(Icons.Rounded.Lyrics, contentDescription = null, tint = Color.White)
          Spacer(Modifier.width(4.dp))
          Text("Info", color = Color.White)
        }
        TextButton(onClick = { showJsonDialog = true }) {
          Icon(Icons.Rounded.Code, contentDescription = null, tint = Color.White)
          Spacer(Modifier.width(4.dp))
          Text("JSON", color = Color.White)
        }
        TextButton(onClick = { showQueueSheet = true }) {
          Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = Color.White)
          Spacer(Modifier.width(4.dp))
          Text("Queue (${playbackState.queue.size})", color = Color.White)
        }
      }
    }
  }

  if (showQueueSheet) {
    var showAiPicksTab by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = { showQueueSheet = false }) {
      Column(modifier = Modifier.padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !showAiPicksTab,
            onClick = { showAiPicksTab = false },
            label = { Text("Up Next Queue (${playbackState.queue.size})") },
          )
          FilterChip(
            selected = showAiPicksTab,
            onClick = { showAiPicksTab = true },
            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
            label = { Text("AI Songs You Love (${aiSuggestedTracks.size})") },
          )
        }
        Spacer(Modifier.height(10.dp))
        val displayedList = if (showAiPicksTab) aiSuggestedTracks else playbackState.queue
        LazyColumn(modifier = Modifier.height(320.dp)) {
          itemsIndexed(displayedList) { idx, qTrack ->
            val current = qTrack.id == track?.id
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .background(if (current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                  .clickable {
                    if (showAiPicksTab) {
                      onSelectShuffleMode(ShuffleMode.AI_SMART)
                      onPlaySuggestedTrack(aiSuggestedTracks, idx)
                    } else {
                      onPlayQueueIndex(idx)
                    }
                    showQueueSheet = false
                  }
                  .padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("${idx + 1}.", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(28.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(qTrack.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(qTrack.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
              }
            }
          }
        }
      }
    }
  }

  if (showLyricsDialog) {
    AlertDialog(
      onDismissRequest = { showLyricsDialog = false },
      title = { Text(track?.title ?: "Track Info") },
      text = {
        Text(
          track?.lyrics?.takeIf { it.isNotBlank() }
            ?: "Artist: ${track?.artist ?: "Unknown"}\nAlbum: ${track?.album ?: "m²s"}\nSource: ${track?.folder ?: "Local"}\nLanguage: ${track?.language ?: "Multi"}\n\nNote: Synchronized lyrics display automatically when embedded or legally licensed for the current track.",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = { TextButton(onClick = { showLyricsDialog = false }) { Text("Close") } },
    )
  }

  if (showPlaylistDialog && track != null) {
    AlertDialog(
      onDismissRequest = { showPlaylistDialog = false },
      title = { Text("Add to Playlist") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          playlists.forEach { pl ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().clickable {
                onAddTrackToPlaylist(pl.id, pl.name, track)
                showPlaylistDialog = false
              },
            ) {
              Text(pl.name, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
            }
          }
          OutlinedTextField(
            value = newPlaylistName,
            onValueChange = { newPlaylistName = it },
            label = { Text("New playlist name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        TextButton(onClick = {
          if (newPlaylistName.isNotBlank()) {
            onCreatePlaylistAndAdd(newPlaylistName, track)
            newPlaylistName = ""
            showPlaylistDialog = false
          }
        }) { Text("Create & Add") }
      },
      dismissButton = { TextButton(onClick = { showPlaylistDialog = false }) { Text("Cancel") } },
    )
  }

  if (showJsonDialog) {
    JsonPlayDialog(
      currentQueue = playbackState.queue,
      onDismiss = { showJsonDialog = false },
      onPlayJson = onPlayJson,
    )
  }
}

fun formatDurationMs(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  val min = totalSec / 60
  val sec = totalSec % 60
  return "%d:%02d".format(min, sec)
}
