package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PlaylistEntity
import com.example.data.local.TrackEntity

private val OFFLINE_TABS = listOf(
  "All Songs",
  "Artists",
  "Albums",
  "Folders",
  "Playlists",
  "Recently Played",
  "Favorites",
)

@Composable
fun OfflineMusicScreen(
  offlineTracks: List<TrackEntity>,
  favoriteTracks: List<TrackEntity>,
  recentlyPlayed: List<TrackEntity>,
  playlists: List<PlaylistEntity>,
  onBack: () -> Unit,
  onScanFolder: (Uri) -> Unit,
  onImportAudioFiles: (List<Uri>) -> Unit,
  onPlayTracks: (List<TrackEntity>, Int) -> Unit,
  onToggleFavorite: (TrackEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedTab by remember { mutableStateOf("All Songs") }
  var searchQuery by remember { mutableStateOf("") }

  val folderPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) onScanFolder(uri)
    }

  val filesPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      if (uris.isNotEmpty()) onImportAudioFiles(uris)
    }

  val filteredOffline =
    remember(offlineTracks, searchQuery) {
      if (searchQuery.isBlank()) offlineTracks
      else offlineTracks.filter {
        it.title.contains(searchQuery, true) ||
          it.artist.contains(searchQuery, true) ||
          it.album.contains(searchQuery, true) ||
          it.folder.contains(searchQuery, true)
      }
    }

  Column(modifier = modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("Offline Music", style = MaterialTheme.typography.titleLarge)
        Text("${offlineTracks.size} songs cached in local library", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }

    // Scan Folder / Pick Files Actions (zero broad storage permission)
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Button(
        onClick = { folderPicker.launch(null) },
        modifier = Modifier.weight(1f).testTag("scan_music_folder_btn"),
      ) {
        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text("Scan Folder", maxLines = 1)
      }
      OutlinedButton(
        onClick = { filesPicker.launch(arrayOf("audio/*")) },
        modifier = Modifier.weight(1f).testTag("pick_audio_files_btn"),
      ) {
        Icon(Icons.Rounded.LibraryMusic, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text("Pick Songs", maxLines = 1)
      }
    }

    Spacer(Modifier.height(10.dp))

    OutlinedTextField(
      value = searchQuery,
      onValueChange = { searchQuery = it },
      placeholder = { Text("Search song, artist, album, folder...") },
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
      singleLine = true,
      shape = RoundedCornerShape(16.dp),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    )

    Spacer(Modifier.height(10.dp))

    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(OFFLINE_TABS) { tab ->
        FilterChip(
          selected = selectedTab == tab,
          onClick = { selectedTab = tab },
          label = { Text(tab) },
        )
      }
    }

    Spacer(Modifier.height(8.dp))

    LazyColumn(
      modifier = Modifier.weight(1f),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 175.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      when (selectedTab) {
        "All Songs" -> {
          if (filteredOffline.isEmpty()) {
            item {
              EmptyOfflineCard(onScanClick = { folderPicker.launch(null) })
            }
          } else {
            itemsIndexed(filteredOffline) { idx, t ->
              OfflineTrackRow(t, { onPlayTracks(filteredOffline, idx) }, { onToggleFavorite(t) })
            }
          }
        }
        "Artists" -> {
          val groups = filteredOffline.groupBy { it.artist }
          items(groups.entries.toList()) { (artist, list) ->
            GroupCard(title = artist, subtitle = "${list.size} songs", onClick = { onPlayTracks(list, 0) })
          }
        }
        "Albums" -> {
          val groups = filteredOffline.groupBy { it.album }
          items(groups.entries.toList()) { (album, list) ->
            GroupCard(title = album, subtitle = "${list.size} tracks", onClick = { onPlayTracks(list, 0) })
          }
        }
        "Folders" -> {
          val groups = filteredOffline.groupBy { it.folder }
          items(groups.entries.toList()) { (folder, list) ->
            GroupCard(title = folder, subtitle = "${list.size} files", onClick = { onPlayTracks(list, 0) })
          }
        }
        "Playlists" -> {
          if (playlists.isEmpty()) {
            item { Text("No playlists yet. Tap '+' on any track in Player or Online Music.", style = MaterialTheme.typography.bodyMedium) }
          } else {
            items(playlists) { pl ->
              GroupCard(title = pl.name, subtitle = "Playlist", onClick = {})
            }
          }
        }
        "Recently Played" -> {
          itemsIndexed(recentlyPlayed) { idx, t ->
            OfflineTrackRow(t, { onPlayTracks(recentlyPlayed, idx) }, { onToggleFavorite(t) })
          }
        }
        "Favorites" -> {
          itemsIndexed(favoriteTracks) { idx, t ->
            OfflineTrackRow(t, { onPlayTracks(favoriteTracks, idx) }, { onToggleFavorite(t) })
          }
        }
      }
    }
  }
}

@Composable
private fun OfflineTrackRow(
  track: TrackEntity,
  onPlay: () -> Unit,
  onToggleFavorite: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
    modifier = Modifier.fillMaxWidth().clickable { onPlay() },
  ) {
    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      }
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${track.artist} • ${track.album} • ${formatDurationMs(track.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
      IconButton(onClick = onToggleFavorite) {
        Icon(
          imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
          contentDescription = "Favorite",
          tint = if (track.isFavorite) Color(0xFFF43F5E) else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp).clickable { onPlay() }) {
        Box(contentAlignment = Alignment.Center) {
          Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(18.dp))
        }
      }
    }
  }
}

@Composable
private fun GroupCard(title: String, subtitle: String, onClick: () -> Unit) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
    modifier = Modifier.fillMaxWidth().clickable { onClick() },
  ) {
    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
      Spacer(Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      Icon(Icons.Rounded.PlayArrow, contentDescription = "Play Group")
    }
  }
}

@Composable
private fun EmptyOfflineCard(onScanClick: () -> Unit) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
      Spacer(Modifier.height(10.dp))
      Text("Your Offline Library is Empty", style = MaterialTheme.typography.titleMedium)
      Spacer(Modifier.height(4.dp))
      Text(
        "Tap 'Scan Folder' once to index your Music/Downloads folder into MMS. It stays cached for instant offline playback with Equalizer & Visualizer.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(Modifier.height(12.dp))
      Button(onClick = onScanClick) { Text("Scan Music Folder") }
    }
  }
}
