package com.example.data.remote

import android.net.Uri
import com.example.data.local.MIN_SONG_DURATION_MS
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Spotify-grade Official Original Music Catalog.
 *
 * Retrieves ONLY genuine commercial studio tracks from Deezer Charts/Search and
 * iTunes Official Music Catalog — strictly rejecting karaoke, fan covers, slowed+reverb,
 * 8D edits, ringtones, tributes, Audius amateur uploads, and Internet Archive recordings.
 */
object OriginalMusicCatalog {
  private const val MAX_SINGLE_TRACK_DURATION_MS = 18L * 60_000L

  private val blockedFakeKeywords = listOf(
    "karaoke",
    "in the style of",
    "originally performed",
    "made famous by",
    "tribute",
    "soundalike",
    "piano cover",
    "guitar cover",
    "violin cover",
    "flute cover",
    "ukulele cover",
    "vocal cover",
    "acoustic cover",
    "cover version",
    "cover by",
    "slowed",
    "reverb",
    "8d audio",
    "8d song",
    "nightcore",
    "sped up",
    "speed up",
    "chipmunk",
    "ringtone",
    "ringback",
    "music box",
    "lullaby",
    "kidz bop",
    "8-bit",
    "type beat",
    "fan made",
    "ai cover",
    "a.i. cover",
    "backing track",
    "minus one",
    "unreleased",
    "leaked",
    "mashup",
    "parody",
    "reaction",
    "tutorial",
    "how to play",
    "prank",
    "1 hour",
    "looped",
  )

  private val blockedFakeArtists = setOf(
    "karaoke",
    "tribute",
    "audius artist",
    "open archive",
    "independent artist",
    "unknown artist",
    "lofi fruits",
    "calm radio",
  )

  fun isAuthenticOriginalSong(
    title: String,
    artist: String,
    album: String = "",
    durationMs: Long = 180_000L,
  ): Boolean {
    val cleanTitle = title.trim()
    val cleanArtist = artist.trim()
    if (cleanTitle.isBlank() || cleanArtist.isBlank()) return false
    if (durationMs in 1L until MIN_SONG_DURATION_MS) return false
    if (durationMs > MAX_SINGLE_TRACK_DURATION_MS) return false

    val artistLower = cleanArtist.lowercase()
    if (blockedFakeArtists.any { artistLower == it || artistLower.contains("karaoke") || artistLower.contains("tribute") }) {
      return false
    }

    val combined = "$cleanTitle $cleanArtist $album".lowercase()
    return blockedFakeKeywords.none { combined.contains(it) }
  }

  /**
   * Checks whether a remote audio stream candidate (from YouTube Music / Piped / Invidious)
   * matches an official studio recording rather than a fan cover, remix, or slowed edit.
   */
  fun isCandidateStreamAuthentic(
    candidateTitle: String,
    candidateChannel: String,
    candidateDurationSec: Long,
    expectedTitle: String,
    expectedArtist: String,
    expectedDurationSec: Long,
  ): Boolean {
    if (candidateDurationSec < MIN_SONG_DURATION_MS / 1000L) return false
    if (candidateDurationSec > MAX_SINGLE_TRACK_DURATION_MS / 1000L) return false

    val expectedLower = "$expectedTitle $expectedArtist".lowercase()
    val candCombined = "$candidateTitle $candidateChannel".lowercase()

    for (kw in blockedFakeKeywords) {
      if (candCombined.contains(kw) && !expectedLower.contains(kw)) {
        return false
      }
    }
    if (candCombined.contains("live at ") && !expectedLower.contains("live")) {
      return false
    }
    if (expectedDurationSec >= 60L && candidateDurationSec > 0L) {
      val diffSec = kotlin.math.abs(candidateDurationSec - expectedDurationSec)
      if (diffSec > 28L) return false
    }
    return true
  }

  fun buildLazyResolveUri(
    title: String,
    artist: String,
    durationSec: Long,
    preferredVideoId: String? = null,
  ): String {
    val builder =
      Uri.Builder()
        .scheme("mms")
        .authority("orig")
        .appendQueryParameter("title", title)
        .appendQueryParameter("artist", artist)
        .appendQueryParameter("durSec", durationSec.coerceAtLeast(60L).toString())
    if (!preferredVideoId.isNullOrBlank()) {
      builder.appendQueryParameter("vid", preferredVideoId)
    }
    return builder.build().toString()
  }

  fun parseLazyResolveUri(uriString: String): LazyResolveSpec? {
    if (!uriString.startsWith("mms://")) return null
    val parsed = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    val title = parsed.getQueryParameter("title")?.trim().orEmpty()
    val artist = parsed.getQueryParameter("artist")?.trim().orEmpty()
    if (title.isBlank()) return null
    val durSec = parsed.getQueryParameter("durSec")?.toLongOrNull() ?: 180L
    val vid = parsed.getQueryParameter("vid")?.trim()?.takeIf { it.isNotBlank() }
    return LazyResolveSpec(title = title, artist = artist, durationSec = durSec, videoId = vid)
  }

  data class LazyResolveSpec(
    val title: String,
    val artist: String,
    val durationSec: Long,
    val videoId: String?,
  )

  fun dedupeNormalizedKey(title: String, artist: String): String {
    val normTitle =
      title
        .lowercase()
        .replace(Regex("\\((feat\\.|with|from)[^)]*\\)"), "")
        .replace(Regex("\\[[^]]*]"), "")
        .replace(Regex("[^a-z0-9\\u0980-\\u09FF\\u0900-\\u097F]+"), " ")
        .trim()
    val normArtist =
      artist
        .lowercase()
        .substringBefore(",")
        .substringBefore("&")
        .replace(Regex("[^a-z0-9\\u0980-\\u09FF\\u0900-\\u097F]+"), " ")
        .trim()
    return "$normTitle|$normArtist"
  }

  suspend fun fetchVerifiedOriginalCatalog(
    category: String,
    searchQuery: String,
    languageFilter: String,
  ): List<TrackEntity> =
    withContext(Dispatchers.IO) {
      val cleanQuery = searchQuery.trim()
      val effectiveLang =
        when {
          !languageFilter.equals("All", ignoreCase = true) -> languageFilter
          category in setOf("Bengali", "Hindi", "English", "Instrumental") -> category
          else -> "All"
        }

      val (countryCode, seedTerms) = resolveCountryAndSeeds(category, effectiveLang, cleanQuery)

      coroutineScope {
        val deezerChartDeferred = async {
          if (cleanQuery.isBlank() && effectiveLang in setOf("All", "English") &&
            category in setOf("Trending", "Popular", "New Releases", "Recommended", "English")
          ) {
            fetchDeezerChartTracks(category, effectiveLang, limit = 28)
          } else {
            emptyList()
          }
        }

        val deezerSearchDeferred = async {
          val q = cleanQuery.ifBlank { seedTerms.firstOrNull().orEmpty() }
          if (q.isNotBlank()) {
            fetchDeezerSearchTracks(q, category, effectiveLang, limit = 22)
          } else {
            emptyList()
          }
        }

        val itunesPrimaryDeferred = async {
          val q = cleanQuery.ifBlank { seedTerms.firstOrNull() ?: "top hits" }
          fetchItunesTracks(q, countryCode, category, effectiveLang, limit = 24)
        }

        val itunesSecondaryDeferred = async {
          val q2 = seedTerms.getOrNull(1)
          if (cleanQuery.isBlank() && !q2.isNullOrBlank()) {
            val secondCountry = if (countryCode == "US") "IN" else countryCode
            fetchItunesTracks(q2, secondCountry, category, effectiveLang, limit = 14)
          } else {
            emptyList()
          }
        }

        val combined =
          (deezerChartDeferred.await() +
            itunesPrimaryDeferred.await() +
            deezerSearchDeferred.await() +
            itunesSecondaryDeferred.await())

        val seenKeys = HashSet<String>()
        val result = mutableListOf<TrackEntity>()
        for (track in combined) {
          if (!isAuthenticOriginalSong(track.title, track.artist, track.album, track.durationMs)) {
            continue
          }
          val key = dedupeNormalizedKey(track.title, track.artist)
          if (seenKeys.add(key)) {
            result.add(track)
          }
          if (result.size >= 36) break
        }
        result
      }
    }

  private fun resolveCountryAndSeeds(
    category: String,
    effectiveLang: String,
    searchQuery: String,
  ): Pair<String, List<String>> {
    if (searchQuery.isNotBlank()) {
      val cc =
        when (effectiveLang.lowercase()) {
          "hindi", "bengali", "tamil", "telugu", "punjabi" -> "IN"
          "spanish" -> "ES"
          else -> "US"
        }
      return cc to listOf(searchQuery)
    }
    return when (effectiveLang.lowercase()) {
      "hindi" -> "IN" to listOf("Arijit Singh Shreya Ghoshal Pritam", "A.R. Rahman Atif Aslam Vishal-Shekhar")
      "bengali" -> "IN" to listOf("Anupam Roy Arijit Singh Bengali", "Shreya Ghoshal Rupam Islam Rabindra Sangeet")
      "tamil" -> "IN" to listOf("Anirudh Ravichander A.R. Rahman", "Sid Sriram Yuvan Shankar Raja")
      "telugu" -> "IN" to listOf("Sid Sriram Thaman S", "Devi Sri Prasad Anirudh")
      "punjabi" -> "IN" to listOf("Diljit Dosanjh AP Dhillon", "Karan Aujla Shubh")
      "spanish" -> "ES" to listOf("Bad Bunny Karol G Shakira", "Feid Rosalia")
      "instrumental" -> "US" to listOf("Ludovico Einaudi Max Richter Yiruma", "Hans Zimmer Ramin Djawadi")
      "english" -> "US" to listOf("The Weeknd Taylor Swift Billie Eilish", "Dua Lipa Bruno Mars Ed Sheeran")
      else ->
        when (category) {
          "New Releases" -> "US" to listOf("Sabrina Carpenter Billie Eilish Kendrick", "Arijit Singh Diljit Dosanjh")
          "Recommended" -> "US" to listOf("Coldplay Imagine Dragons The Weeknd", "Pritam Arijit Singh A.R. Rahman")
          else -> "US" to listOf("The Weeknd Taylor Swift Bruno Mars", "Arijit Singh Pritam Shreya Ghoshal")
        }
    }
  }

  private fun fetchDeezerChartTracks(
    category: String,
    effectiveLang: String,
    limit: Int,
  ): List<TrackEntity> {
    val json = httpGet("https://api.deezer.com/chart/0/tracks?limit=$limit") ?: return emptyList()
    return parseDeezerTrackList(json, category, effectiveLang)
  }

  private fun fetchDeezerSearchTracks(
    query: String,
    category: String,
    effectiveLang: String,
    limit: Int,
  ): List<TrackEntity> {
    val enc = URLEncoder.encode(query, "UTF-8")
    val json = httpGet("https://api.deezer.com/search/track?q=$enc&limit=$limit") ?: return emptyList()
    return parseDeezerTrackList(json, category, effectiveLang)
  }

  internal fun parseDeezerTrackList(
    rawJson: String,
    category: String,
    effectiveLang: String,
  ): List<TrackEntity> {
    val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
    val data = root.optJSONArray("data") ?: return emptyList()
    val out = mutableListOf<TrackEntity>()
    for (i in 0 until data.length()) {
      val item = data.optJSONObject(i) ?: continue
      val title = item.optString("title").trim().ifEmpty { continue }
      val durSec = item.optLong("duration", 0L)
      val durationMs = durSec * 1000L
      if (durationMs < MIN_SONG_DURATION_MS) continue
      val artistObj = item.optJSONObject("artist") ?: continue
      val artist = artistObj.optString("name").trim().ifEmpty { continue }
      val albumObj = item.optJSONObject("album")
      val album = albumObj?.optString("title")?.trim().orEmpty().ifEmpty { "Single" }
      val cover =
        albumObj?.optString("cover_xl")?.takeIf { it.startsWith("http") }
          ?: albumObj?.optString("cover_big")?.takeIf { it.startsWith("http") }
          ?: albumObj?.optString("cover_medium")?.takeIf { it.startsWith("http") }

      if (!isAuthenticOriginalSong(title, artist, album, durationMs)) continue
      val key = dedupeNormalizedKey(title, artist)
      out.add(
        TrackEntity(
          id = "orig_${key.hashCode()}",
          title = title.take(90),
          artist = artist.take(65),
          album = album.take(80),
          folder = "Spotify Catalog • Official",
          durationMs = durationMs,
          mediaUri = buildLazyResolveUri(title, artist, durSec),
          artworkUri = cover,
          isOnline = true,
          category = category,
          language = if (effectiveLang == "All") "Original" else effectiveLang,
        )
      )
    }
    return out
  }

  private fun fetchItunesTracks(
    query: String,
    countryCode: String,
    category: String,
    effectiveLang: String,
    limit: Int,
  ): List<TrackEntity> {
    val enc = URLEncoder.encode(query, "UTF-8")
    val url =
      "https://itunes.apple.com/search?term=$enc&media=music&entity=song&country=$countryCode&limit=$limit"
    val json = httpGet(url) ?: return emptyList()
    return parseItunesTrackList(json, category, effectiveLang)
  }

  internal fun parseItunesTrackList(
    rawJson: String,
    category: String,
    effectiveLang: String,
  ): List<TrackEntity> {
    val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
    val results = root.optJSONArray("results") ?: return emptyList()
    val out = mutableListOf<TrackEntity>()
    for (i in 0 until results.length()) {
      val item = results.optJSONObject(i) ?: continue
      if (item.optString("kind") != "song") continue
      val title = item.optString("trackName").trim().ifEmpty { continue }
      val artist = item.optString("artistName").trim().ifEmpty { continue }
      val album = item.optString("collectionName").trim().ifEmpty { "Single" }
      val durationMs = item.optLong("trackTimeMillis", 0L)
      if (durationMs < MIN_SONG_DURATION_MS) continue

      if (!isAuthenticOriginalSong(title, artist, album, durationMs)) continue

      val artRaw = item.optString("artworkUrl100").trim()
      val hdArt =
        if (artRaw.startsWith("http")) {
          artRaw.replace("100x100bb", "600x600bb")
        } else null

      val durSec = (durationMs / 1000L).coerceAtLeast(60L)
      val key = dedupeNormalizedKey(title, artist)
      out.add(
        TrackEntity(
          id = "orig_${key.hashCode()}",
          title = title.take(90),
          artist = artist.take(65),
          album = album.take(80),
          folder = "Spotify Catalog • Official",
          durationMs = durationMs,
          mediaUri = buildLazyResolveUri(title, artist, durSec),
          artworkUri = hdArt,
          isOnline = true,
          category = category,
          language = if (effectiveLang == "All") "Original" else effectiveLang,
        )
      )
    }
    return out
  }

  private fun httpGet(url: String): String? =
    runCatching {
      val req = Request.Builder().url(url).build()
      NetworkModule.okHttpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) null else resp.body?.string()
      }
    }.getOrNull()
}
