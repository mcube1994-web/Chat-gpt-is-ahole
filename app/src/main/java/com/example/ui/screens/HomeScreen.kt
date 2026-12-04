package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpatialAudio
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import coil.compose.AsyncImage
import com.example.R
import com.example.audio.ShuffleMode
import com.example.data.local.BookEntity
import com.example.data.local.MmsSettings
import com.example.data.local.TrackEntity
import com.example.data.local.VideoEntity
import com.example.ui.UnifiedOnlineSearchState
import com.example.ui.components.JsonPlayDialog
import com.example.ui.components.MmsRoute
import com.example.ui.components.SCENIC_SCENES
import com.example.ui.components.ScenicGifThumbnail
import com.example.ui.components.resolveTimeOfDayPeriod
import com.example.ui.theme.RoyalChampagne
import com.example.ui.theme.RoyalGold

@Composable
fun HomeScreen(
  settings: MmsSettings,
  activeScenicIndex: Int,
  effectiveHour: Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY),
  isDay: Boolean? = null,
  recentlyPlayed: List<TrackEntity>,
  aiSuggestedTracks: List<TrackEntity> = emptyList(),
  trendingMusic: List<TrackEntity>,
  offlineTracks: List<TrackEntity>,
  recentlyReadBooks: List<BookEntity>,
  recommendedBooks: List<BookEntity>,
  audiobooks: List<BookEntity>,
  unifiedSearch: UnifiedOnlineSearchState = UnifiedOnlineSearchState(),
  onNavigate: (MmsRoute) -> Unit,
  onPlayTracks: (List<TrackEntity>, Int) -> Unit,
  onPlayAiMix: (Int) -> Unit = {},
  onSelectShuffleMode: (ShuffleMode) -> Unit = {},
  onUnifiedSearch: (String) -> Unit = {},
  onClearUnifiedSearch: () -> Unit = {},
  onPlayMovie: (VideoEntity) -> Unit = {},
  onPlayAudiobook: (BookEntity) -> Unit = {},
  onOpenBook: (BookEntity) -> Unit,
  onCycleWeather: () -> Unit,
  onSyncLocationWeather: () -> Unit = {},
  onSelectScenic: (Int) -> Unit,
  onPlayJson: (String, Boolean) -> String? = { _, _ -> null },
  onOpenJuno: () -> Unit = {},
  onSearchOnlineMusic: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var showSearchDialog by remember { mutableStateOf(false) }
  var showInfoDialog by remember { mutableStateOf(false) }
  var showScenicPicker by remember { mutableStateOf(false) }
  var showJsonDialog by remember { mutableStateOf(false) }
  var searchQuery by remember { mutableStateOf(unifiedSearch.query) }

  val currentScene = SCENIC_SCENES.getOrElse(activeScenicIndex) { SCENIC_SCENES.first() }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(bottom = 170.dp),
    verticalArrangement = Arrangement.spacedBy(18.dp),
  ) {
    // 1. Top App Bar
    item {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier =
            Modifier.size(46.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(
                Brush.linearGradient(
                  listOf(RoyalGold.copy(alpha = 0.28f), MaterialTheme.colorScheme.primaryContainer)
                )
              )
              .border(1.25.dp, Brush.linearGradient(listOf(RoyalChampagne, RoyalGold)), RoundedCornerShape(14.dp)),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "m²s",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = RoyalChampagne,
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "MMS Royal Studio",
              style = MaterialTheme.typography.headlineSmall,
              color = MaterialTheme.colorScheme.onBackground,
            )
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = RoyalGold.copy(alpha = 0.18f),
              modifier = Modifier.border(1.dp, RoyalGold.copy(alpha = 0.55f), RoundedCornerShape(8.dp)),
            ) {
              Text(
                text = "VIP",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = RoyalChampagne,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
              )
            }
          }
          Text(
            text = "360° AI Audio • 4K HDR+ Cinema • Story Voice",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(onClick = onOpenJuno, modifier = Modifier.testTag("home_juno_button")) {
          Icon(Icons.Rounded.Mic, contentDescription = "Voice Assistant (Mike / Juno)", tint = RoyalGold)
        }
        IconButton(onClick = { showSearchDialog = true }, modifier = Modifier.testTag("home_search_button")) {
          Icon(Icons.Rounded.Search, contentDescription = "Search MMS")
        }
        IconButton(onClick = { onNavigate(MmsRoute.SETTINGS) }, modifier = Modifier.testTag("home_settings_button")) {
          Icon(Icons.Rounded.Settings, contentDescription = "Settings")
        }
        IconButton(onClick = { showInfoDialog = true }, modifier = Modifier.testTag("home_info_button")) {
          Icon(Icons.Rounded.Info, contentDescription = "App Info")
        }
      }
    }

    // 1B. Single Unified All-Online Search Bar (Music, Movies, eBooks & Audiobooks)
    item {
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Search all online: Music, Movies, Books & Audio...") },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
          trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
              if (searchQuery.isNotBlank() || unifiedSearch.query.isNotBlank()) {
                IconButton(
                  onClick = {
                    searchQuery = ""
                    onClearUnifiedSearch()
                  },
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                }
              }
              TextButton(
                onClick = {
                  val q = searchQuery.trim()
                  if (q.isNotBlank()) onUnifiedSearch(q)
                },
                modifier = Modifier.testTag("unified_online_search_go"),
              ) { Text("Search") }
            }
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
          keyboardActions =
            KeyboardActions(
              onSearch = {
                val q = searchQuery.trim()
                if (q.isNotBlank()) onUnifiedSearch(q)
              }
            ),
          shape = RoundedCornerShape(18.dp),
          modifier = Modifier.fillMaxWidth().testTag("unified_online_search_input"),
        )

        if (unifiedSearch.query.isNotBlank()) {
          UnifiedOnlineSearchResultsCard(
            state = unifiedSearch,
            onClear = {
              searchQuery = ""
              onClearUnifiedSearch()
            },
            onPlayMusic = onPlayTracks,
            onOpenAllOnlineMusic = { onSearchOnlineMusic(unifiedSearch.query) },
            onPlayMovie = onPlayMovie,
            onOpenBook = onOpenBook,
            onPlayAudiobook = onPlayAudiobook,
          )
        }
      }
    }

    // 2. Active Animated Scenic Environment Banner + Live 15-GIF Strip
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
          shape = RoundedCornerShape(20.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.62f),
          modifier =
            Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp)
              .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
              .clickable { showScenicPicker = true },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            ScenicGifThumbnail(
              sceneIndex = activeScenicIndex,
              modifier =
                Modifier.size(48.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "${currentScene.name} (${activeScenicIndex + 1}/15)",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text =
                  if (settings.autoScenicByTimeWeather) {
                    val cityPart = settings.locationCityLabel.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
                    "${resolveTimeOfDayPeriod(effectiveHour, isDay)} • ${settings.weatherCondition}$cityPart"
                  } else {
                    "Manual GIF Backdrop • Tap for all 15"
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            IconButton(
              onClick = onSyncLocationWeather,
              modifier = Modifier.size(36.dp).testTag("home_location_weather_btn"),
            ) {
              Icon(
                Icons.Rounded.MyLocation,
                contentDescription = "Sync weather & time by location",
                tint = if (settings.locationCityLabel.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
            Spacer(Modifier.width(4.dp))
            FilterChip(
              selected = settings.autoScenicByTimeWeather,
              onClick = onCycleWeather,
              leadingIcon = { Icon(Icons.Rounded.WbSunny, contentDescription = null, modifier = Modifier.size(16.dp)) },
              label = { Text(settings.weatherCondition, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }

        // 15 Animated GIFs Strip (Time Morning->Night & Weather)
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          items(SCENIC_SCENES) { sc ->
            val selected = sc.index == activeScenicIndex
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.68f),
              modifier =
                Modifier.width(92.dp)
                  .border(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(14.dp),
                  )
                  .clickable { onSelectScenic(sc.index) },
            ) {
              Column(modifier = Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ScenicGifThumbnail(
                  sceneIndex = sc.index,
                  modifier = Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(9.dp)),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                  text = "${sc.index + 1}. ${sc.name}",
                  style = MaterialTheme.typography.labelSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
    }

    // 2B. Royal Concierge Hero Card — 1-Tap Instant AI Radio / Resume + Hands-Free Voice
    item {
      val heroTrack = recentlyPlayed.firstOrNull() ?: aiSuggestedTracks.firstOrNull() ?: trendingMusic.firstOrNull()
      val period = resolveTimeOfDayPeriod(effectiveHour, isDay)
      Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
              Brush.linearGradient(
                listOf(Color(0xFF1A1426), Color(0xFF0E172B), Color(0xFF191207))
              )
            )
            .border(
              width = 1.2.dp,
              brush = Brush.linearGradient(listOf(RoyalGold.copy(alpha = 0.75f), Color(0xFF38BDF8).copy(alpha = 0.45f))),
              shape = RoundedCornerShape(22.dp),
            )
            .clickable {
              if (aiSuggestedTracks.isNotEmpty()) onPlayAiMix(0)
              else if (heroTrack != null) onPlayTracks(trendingMusic.ifEmpty { offlineTracks }, 0)
              else onNavigate(MmsRoute.ONLINE_MUSIC)
            }
            .testTag("home_royal_concierge_card"),
      ) {
        Row(
          modifier = Modifier.padding(14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Box(
            modifier =
              Modifier.size(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.radialGradient(listOf(RoyalGold.copy(alpha = 0.35f), Color(0xFF1E1B4B)))),
            contentAlignment = Alignment.Center,
          ) {
            if (heroTrack?.artworkUri != null) {
              AsyncImage(
                model = heroTrack.artworkUri,
                contentDescription = heroTrack.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
            } else {
              Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = RoyalChampagne, modifier = Modifier.size(26.dp))
            }
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "$period Royal Lounge",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = RoyalChampagne,
            )
            Text(
              text = heroTrack?.title ?: "Launch AI 360° Surround Mix",
              style = MaterialTheme.typography.titleMedium,
              color = Color.White,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Instant Next-Song Buffer • 10-Band AI EQ • Say \"Hey Mike\"",
              style = MaterialTheme.typography.labelSmall,
              color = Color(0xFFCBD5E1),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Surface(
            shape = CircleShape,
            color = RoyalGold,
            modifier = Modifier.size(42.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(Icons.Rounded.PlayArrow, contentDescription = "Start Royal Mix", tint = Color(0xFF140E02), modifier = Modifier.size(24.dp))
            }
          }
        }
      }
    }

    // 3. Primary 4 Gateways (2x2 Bento Grid)
    item {
      Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Gateways",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
          GatewayCard(
            title = "Online Music",
            subtitle = "Legal open streams",
            icon = Icons.Rounded.Public,
            drawableRes = R.drawable.img_thumb_tech_1796322861478,
            accent = Color(0xFF06B6D4),
            onClick = { onNavigate(MmsRoute.ONLINE_MUSIC) },
            modifier = Modifier.weight(1f).testTag("gateway_online_music"),
          )
          GatewayCard(
            title = "Offline Music",
            subtitle = "${offlineTracks.size} cached tracks",
            icon = Icons.Rounded.LibraryMusic,
            drawableRes = R.drawable.img_thumb_mystery_1796322861974,
            accent = Color(0xFF6366F1),
            onClick = { onNavigate(MmsRoute.OFFLINE_MUSIC) },
            modifier = Modifier.weight(1f).testTag("gateway_offline_music"),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
          GatewayCard(
            title = "Movies",
            subtitle = "Fullscreen auto-rotate",
            icon = Icons.Rounded.Movie,
            drawableRes = R.drawable.img_thumb_film_1796322864074,
            accent = Color(0xFFF43F5E),
            onClick = { onNavigate(MmsRoute.MOVIES) },
            modifier = Modifier.weight(1f).testTag("gateway_movies"),
          )
          GatewayCard(
            title = "eBooks & Audio",
            subtitle = "Read & Story Voice",
            icon = Icons.Rounded.AutoStories,
            drawableRes = R.drawable.img_thumb_mystery_1796322861974,
            accent = Color(0xFF10B981),
            onClick = { onNavigate(MmsRoute.EBOOKS) },
            modifier = Modifier.weight(1f).testTag("gateway_books"),
          )
        }
      }
    }

    // 4. Quick Access Strip
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Quick Access",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          item {
            QuickAccessPill("Hey Juno", Icons.Rounded.Mic, Color(0xFFF43F5E)) {
              onOpenJuno()
            }
          }
          item {
            QuickAccessPill("15 Visualizers", Icons.Rounded.GraphicEq, Color(0xFF06B6D4)) {
              onNavigate(MmsRoute.VISUALIZER)
            }
          }
          item {
            QuickAccessPill("Dolby & EQ", Icons.Rounded.Equalizer, Color(0xFF6366F1)) {
              onNavigate(MmsRoute.EQUALIZER)
            }
          }
          item {
            QuickAccessPill("IMAX & Drum FX", Icons.Rounded.SpatialAudio, Color(0xFFF59E0B)) {
              onNavigate(MmsRoute.SOUND_ENV)
            }
          }
          item {
            QuickAccessPill("Audiobooks", Icons.Rounded.Headphones, Color(0xFF10B981)) {
              onNavigate(MmsRoute.AUDIOBOOKS)
            }
          }
          item {
            QuickAccessPill("Hands-Free Lock", Icons.Rounded.Lock, Color(0xFF38BDF8)) {
              onNavigate(MmsRoute.HANDS_FREE)
            }
          }
          item {
            QuickAccessPill("JSON Play Song", Icons.Rounded.Code, Color(0xFFA855F7)) {
              showJsonDialog = true
            }
          }
          item {
            QuickAccessPill("Story Voice TTS", Icons.Rounded.RecordVoiceOver, Color(0xFFF43F5E)) {
              onNavigate(MmsRoute.EBOOKS)
            }
          }
        }
      }
    }

    // 4B. AI Picks • Songs You Love + Dual Shuffle Mix
    if (aiSuggestedTracks.isNotEmpty()) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(20.dp))
              Spacer(Modifier.width(6.dp))
              Text("Songs You Love • AI Picks", style = MaterialTheme.typography.titleLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              FilterChip(
                selected = false,
                onClick = {
                  onSelectShuffleMode(ShuffleMode.NORMAL)
                  onPlayTracks(aiSuggestedTracks, 0)
                },
                leadingIcon = { Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text("Normal", style = MaterialTheme.typography.labelSmall) },
              )
              FilterChip(
                selected = true,
                onClick = { onPlayAiMix(0) },
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text("AI Mix", style = MaterialTheme.typography.labelSmall) },
              )
            }
          }
          LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(aiSuggestedTracks.take(12)) { idx, track ->
              Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                modifier =
                  Modifier.width(152.dp)
                    .border(1.dp, Color(0xFF38BDF8).copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                    .clickable { onPlayAiMix(idx) },
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  Box(
                    modifier = Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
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
                      Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Surface(
                      shape = CircleShape,
                      color = Color(0xFF06B6D4),
                      modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(30.dp),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play AI Pick", tint = Color.White, modifier = Modifier.size(18.dp))
                      }
                    }
                  }
                  Spacer(modifier = Modifier.height(8.dp))
                  Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  Text(track.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }
          }
        }
      }
    }

    // 5. Recently Played
    if (recentlyPlayed.isNotEmpty()) {
      item {
        TrackShelf(
          title = "Recently Played",
          tracks = recentlyPlayed,
          onPlayAt = { idx -> onPlayTracks(recentlyPlayed, idx) },
        )
      }
    }

    // 6. Trending Music
    if (trendingMusic.isNotEmpty()) {
      item {
        TrackShelf(
          title = "Trending Music",
          tracks = trendingMusic,
          onPlayAt = { idx -> onPlayTracks(trendingMusic, idx) },
        )
      }
    }

    // 7. Continue Listening (Audiobooks)
    if (audiobooks.isNotEmpty()) {
      item {
        BookShelf(
          title = "Continue Listening (Audiobooks)",
          books = audiobooks.take(10),
          onBookClick = { onNavigate(MmsRoute.AUDIOBOOKS) },
        )
      }
    }

    // 8. Recently Read
    if (recentlyReadBooks.isNotEmpty()) {
      item {
        BookShelf(
          title = "Recently Read",
          books = recentlyReadBooks,
          onBookClick = onOpenBook,
        )
      }
    }

    // 9. Recommended Books
    if (recommendedBooks.isNotEmpty()) {
      item {
        BookShelf(
          title = "Recommended Books",
          books = recommendedBooks.take(12),
          onBookClick = onOpenBook,
        )
      }
    }
  }

  // Unified Search Dialog
  if (showSearchDialog) {
    val allTracks = (offlineTracks + trendingMusic).distinctBy { it.id }
    val matchedTracks =
      if (searchQuery.isBlank()) allTracks.take(5)
      else allTracks.filter {
        it.title.contains(searchQuery, true) || it.artist.contains(searchQuery, true)
      }.take(8)
    val matchedBooks =
      if (searchQuery.isBlank()) recommendedBooks.take(4)
      else (recommendedBooks + recentlyReadBooks).distinctBy { it.id }.filter {
        it.title.contains(searchQuery, true) || it.author.contains(searchQuery, true)
      }.take(6)

    AlertDialog(
      onDismissRequest = { showSearchDialog = false },
      title = { Text("Search Everything in m²s") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            label = { Text("Search any song (e.g. Billie Jean) or book...") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
              onSearch = {
                val q = searchQuery.trim().ifBlank { "Billie Jean" }
                showSearchDialog = false
                onUnifiedSearch(q)
              }
            ),
            modifier = Modifier.fillMaxWidth().testTag("home_search_input"),
          )
          Button(
            onClick = {
              val q = searchQuery.trim().ifBlank { "Billie Jean" }
              showSearchDialog = false
              onUnifiedSearch(q)
            },
            modifier = Modifier.fillMaxWidth().testTag("home_search_online_ytm_btn"),
          ) {
            Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
              "Search All Online for \"${searchQuery.trim().ifBlank { "Billie Jean" }}\"",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (matchedTracks.isNotEmpty()) {
            Text("Music", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            matchedTracks.forEachIndexed { idx, t ->
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                      showSearchDialog = false
                      onPlayTracks(matchedTracks, idx)
                    }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${t.title} — ${t.artist}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
              }
            }
          }
          if (matchedBooks.isNotEmpty()) {
            Text("Books", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            matchedBooks.forEach { b ->
              Row(
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                      showSearchDialog = false
                      onOpenBook(b)
                    }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${b.title} — ${b.author}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = { showSearchDialog = false }) { Text("Close") } },
    )
  }

  // 15-GIF Scenic Picker Dialog
  if (showScenicPicker) {
    AlertDialog(
      onDismissRequest = { showScenicPicker = false },
      title = { Text("15 Time & Weather Scenic GIFs") },
      text = {
        LazyColumn(modifier = Modifier.height(360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          items(SCENIC_SCENES) { sc ->
            val selected = sc.index == activeScenicIndex
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxWidth().clickable {
                onSelectScenic(sc.index)
                showScenicPicker = false
              },
            ) {
              Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                ScenicGifThumbnail(
                  sceneIndex = sc.index,
                  modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text("${sc.index + 1}. ${sc.name}", style = MaterialTheme.typography.titleMedium)
                  Text(sc.contextTag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
            }
          }
        }
      },
      confirmButton = {
        Row {
          TextButton(onClick = {
            onCycleWeather()
            showScenicPicker = false
          }) { Text("Auto Time/Weather") }
          TextButton(onClick = { showScenicPicker = false }) { Text("Done") }
        }
      },
    )
  }

  if (showJsonDialog) {
    JsonPlayDialog(
      currentQueue = trendingMusic.ifEmpty { offlineTracks },
      onDismiss = { showJsonDialog = false },
      onPlayJson = onPlayJson,
    )
  }

  // App Info Dialog
  if (showInfoDialog) {
    AlertDialog(
      onDismissRequest = { showInfoDialog = false },
      title = { Text("m²s • MMS Entertainment") },
      text = {
        Text(
          "All-in-one Android 11–17 entertainment engine:\n" +
            "• High-Resolution 2048-pt 120Hz FFT & Beat Detection\n" +
            "• Vizz.fm Top 15 Visualizers + Circular Album Pulse\n" +
            "• 15 Time & Weather Adaptive Animated Scenic GIFs\n" +
            "• Lock-Screen Hands-Free Mode + JSON Play Song\n" +
            "• Hardware Equalizer + Dolby Atmos, IMAX & Drum FX\n" +
            "• Legal Open-Access Online Music, eBooks & Audiobooks\n" +
            "• Natural Bengali, Hindi & English Story Voice TTS",
          style = MaterialTheme.typography.bodyMedium,
        )
      },
      confirmButton = { TextButton(onClick = { showInfoDialog = false }) { Text("Got it") } },
    )
  }
}

@Composable
private fun GatewayCard(
  title: String,
  subtitle: String,
  icon: ImageVector,
  drawableRes: Int,
  accent: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(22.dp),
    modifier =
      modifier.height(124.dp)
        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
        .clickable(onClick = onClick),
  ) {
    Box(modifier = Modifier.fillMaxSize()) {
      Image(
        painter = painterResource(id = drawableRes),
        contentDescription = title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      Box(
        modifier =
          Modifier.fillMaxSize()
            .background(
              Brush.verticalGradient(
                listOf(Color(0xFF070B14).copy(alpha = 0.35f), Color(0xFF070B14).copy(alpha = 0.88f))
              )
            )
      )
      Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        Surface(shape = CircleShape, color = accent.copy(alpha = 0.28f), modifier = Modifier.size(34.dp)) {
          Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
          }
        }
        Column {
          Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
          Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFFCBD5E1), maxLines = 1)
        }
      }
    }
  }
}

@Composable
private fun QuickAccessPill(
  label: String,
  icon: ImageVector,
  accent: Color,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
    modifier =
      Modifier.border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
        .clickable(onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(8.dp))
      Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
  }
}

@Composable
private fun TrackShelf(
  title: String,
  tracks: List<TrackEntity>,
  onPlayAt: (Int) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      itemsIndexed(tracks.take(12)) { idx, track ->
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
          modifier = Modifier.width(152.dp).clickable { onPlayAt(idx) },
        ) {
          Column(modifier = Modifier.padding(10.dp)) {
            Box(
              modifier = Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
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
                Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
              }
              Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).size(30.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(18.dp))
                }
              }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@Composable
private fun BookShelf(
  title: String,
  books: List<BookEntity>,
  onBookClick: (BookEntity) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      items(books) { book ->
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
          modifier = Modifier.width(142.dp).clickable { onBookClick(book) },
        ) {
          Column(modifier = Modifier.padding(10.dp)) {
            Box(
              modifier = Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              if (book.coverUrl != null) {
                AsyncImage(
                  model = book.coverUrl,
                  contentDescription = book.title,
                  contentScale = ContentScale.Crop,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                Icon(Icons.Rounded.AutoStories, contentDescription = null, modifier = Modifier.size(38.dp), tint = MaterialTheme.colorScheme.secondary)
              }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@Composable
private fun UnifiedOnlineSearchResultsCard(
  state: UnifiedOnlineSearchState,
  onClear: () -> Unit,
  onPlayMusic: (List<TrackEntity>, Int) -> Unit,
  onOpenAllOnlineMusic: () -> Unit,
  onPlayMovie: (VideoEntity) -> Unit,
  onOpenBook: (BookEntity) -> Unit,
  onPlayAudiobook: (BookEntity) -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
        .testTag("unified_online_search_results"),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (state.isSearching) "Searching all online sources..." else "${state.totalCount} results for \"${state.query}\"",
            style = MaterialTheme.typography.titleMedium,
          )
          Text(
            text = "Original Music Catalog • YouTube Music • Archive Movies • eBooks",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (state.isSearching) {
          CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
          TextButton(onClick = onClear) { Text("Clear") }
        }
      }

      if (state.music.isNotEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("Online & Library Music (${state.music.size})", style = MaterialTheme.typography.labelLarge, color = Color(0xFF06B6D4))
          TextButton(onClick = onOpenAllOnlineMusic) { Text("Full Music View") }
        }
        state.music.take(5).forEachIndexed { idx, track ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onPlayMusic(state.music, idx) }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color(0xFF06B6D4), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(track.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text("${track.artist} • ${track.language}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play", tint = MaterialTheme.colorScheme.primary)
          }
        }
      }

      if (state.movies.isNotEmpty()) {
        Text("Movies & Videos (${state.movies.size})", style = MaterialTheme.typography.labelLarge, color = Color(0xFFF43F5E))
        state.movies.take(4).forEach { vid ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onPlayMovie(vid) }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.Movie, contentDescription = null, tint = Color(0xFFF43F5E), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(vid.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.PlayArrow, contentDescription = "Watch", tint = Color(0xFFF43F5E))
          }
        }
      }

      if (state.books.isNotEmpty()) {
        Text("eBooks (${state.books.size})", style = MaterialTheme.typography.labelLarge, color = Color(0xFF10B981))
        state.books.take(4).forEach { book ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenBook(book) }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.AutoStories, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("${book.title} — ${book.author}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }

      if (state.audiobooks.isNotEmpty()) {
        Text("Audiobooks (${state.audiobooks.size})", style = MaterialTheme.typography.labelLarge, color = Color(0xFFF59E0B))
        state.audiobooks.take(4).forEach { ab ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onPlayAudiobook(ab) }
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.Headphones, contentDescription = null, tint = Color(0xFFF59E0B), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("${ab.title} — ${ab.author}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }

      if (!state.isSearching && state.totalCount == 0) {
        Text(
          "No matches found right now. Try another title or tap Full Music View to open YouTube Music Web.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onOpenAllOnlineMusic) { Text("Search in YouTube Music Web") }
      }
    }
  }
}
