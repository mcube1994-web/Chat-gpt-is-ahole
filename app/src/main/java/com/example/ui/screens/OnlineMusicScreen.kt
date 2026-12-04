package com.example.ui.screens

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
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.PlaylistEntity
import com.example.data.local.TrackEntity

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.components.JsonPlayDialog

private val ONLINE_SECTIONS = listOf(
  "Trending",
  "Popular",
  "New Releases",
  "Recommended",
  "Bengali",
  "Hindi",
  "English",
  "Instrumental",
  "YouTube Music",
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun OnlineMusicScreen(
  selectedCategory: String,
  tracks: List<TrackEntity>,
  playlists: List<PlaylistEntity>,
  isLoading: Boolean,
  errorMessage: String?,
  onBack: () -> Unit,
  onSelectCategory: (String, String) -> Unit,
  onPlayTracks: (List<TrackEntity>, Int) -> Unit,
  onAddTrackToPlaylist: (Long, String, TrackEntity) -> Unit,
  onCreatePlaylistAndAdd: (String, TrackEntity?) -> Unit,
  onPlayJson: (String, Boolean) -> String? = { _, _ -> null },
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  var trackForPlaylist by remember { mutableStateOf<TrackEntity?>(null) }
  var showJsonDialog by remember { mutableStateOf(false) }
  var newPlaylistName by remember { mutableStateOf("") }
  val isYouTubeMusicMode = selectedCategory == "YouTube Music"

  Column(modifier = modifier.fillMaxSize()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("Online Music", style = MaterialTheme.typography.titleLarge)
        Text(
          if (isYouTubeMusicMode) "Official YouTube Music Web Gateway" else "Legal Open Streams (Audius & Archive.org) • ExoPlayer",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(onClick = { showJsonDialog = true }, modifier = Modifier.testTag("online_json_play_btn")) {
        Icon(Icons.Rounded.Code, contentDescription = "JSON Play Song")
      }
      IconButton(onClick = { onSelectCategory(selectedCategory, searchQuery) }) {
        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
      }
    }

    if (!isYouTubeMusicMode) {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search songs, artists, albums...") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
          TextButton(onClick = { onSelectCategory(selectedCategory, searchQuery) }) { Text("Go") }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("online_music_search"),
      )
      Spacer(Modifier.height(10.dp))
    }

    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items(ONLINE_SECTIONS) { cat ->
        FilterChip(
          selected = selectedCategory == cat,
          onClick = { onSelectCategory(cat, searchQuery) },
          label = { Text(cat) },
        )
      }
    }

    Spacer(Modifier.height(10.dp))

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (isYouTubeMusicMode) {
        AndroidView(
          factory = { ctx ->
            WebView(ctx).apply {
              layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
              settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
              }
              webViewClient = WebViewClient()
              loadUrl("https://music.youtube.com")
            }
          },
          modifier = Modifier.fillMaxSize().padding(bottom = 140.dp),
        )
      } else when {
        isLoading && tracks.isEmpty() -> {
          Column(modifier = Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            Spacer(Modifier.height(10.dp))
            Text("Fetching verified open-access streams...", style = MaterialTheme.typography.bodySmall)
          }
        }
        errorMessage != null && tracks.isEmpty() -> {
          Column(modifier = Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(errorMessage, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = { onSelectCategory(selectedCategory, searchQuery) }) { Text("Retry") }
          }
        }
        else -> {
          LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 175.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            itemsIndexed(tracks) { idx, track ->
              Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                modifier = Modifier.fillMaxWidth().clickable { onPlayTracks(tracks, idx) },
              ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                  Box(
                    modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                  ) {
                    if (track.artworkUri != null) {
                      AsyncImage(
                        model = track.artworkUri,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                      )
                    } else {
                      Icon(Icons.Rounded.MusicNote, contentDescription = null)
                    }
                  }
                  Spacer(Modifier.width(12.dp))
                  Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${track.artist} • ${track.category}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  IconButton(onClick = { trackForPlaylist = track }) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = "Add to Playlist")
                  }
                  Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp).clickable { onPlayTracks(tracks, idx) },
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  trackForPlaylist?.let { target ->
    AlertDialog(
      onDismissRequest = { trackForPlaylist = null },
      title = { Text("Add to Playlist") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          playlists.forEach { pl ->
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().clickable {
                onAddTrackToPlaylist(pl.id, pl.name, target)
                trackForPlaylist = null
              },
            ) {
              Text(pl.name, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.titleMedium)
            }
          }
          OutlinedTextField(
            value = newPlaylistName,
            onValueChange = { newPlaylistName = it },
            label = { Text("Create new playlist") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        TextButton(onClick = {
          if (newPlaylistName.isNotBlank()) {
            onCreatePlaylistAndAdd(newPlaylistName, target)
            newPlaylistName = ""
            trackForPlaylist = null
          }
        }) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { trackForPlaylist = null }) { Text("Cancel") } },
    )
  }

  if (showJsonDialog) {
    JsonPlayDialog(
      currentQueue = tracks,
      onDismiss = { showJsonDialog = false },
      onPlayJson = onPlayJson,
    )
  }
}
