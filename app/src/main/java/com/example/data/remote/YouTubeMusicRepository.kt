package com.example.data.remote

import com.example.data.local.MIN_SONG_DURATION_MS
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Fetches YouTube Music songs via public Piped and Invidious JSON instances,
 * resolving direct audio stream URLs for native ExoPlayer playback with AI EQ & Vizz.fm visualizer.
 * Strictly enforces >= 60 seconds minimum song duration.
 */
object YouTubeMusicRepository {
  private val pipedMirrors = listOf(
    "https://pipedapi.kavin.rocks",
    "https://pipedapi.adminforge.de",
    "https://pipedapi.r4fo.com",
  )

  private val invidiousMirrors = listOf(
    "https://inv.nadeko.net",
    "https://invidious.nerdvpn.de",
    "https://yt.artemislena.eu",
  )

  val SUPPORTED_LANGUAGES = listOf(
    "All",
    "English",
    "Hindi",
    "Bengali",
    "Tamil",
    "Telugu",
    "Punjabi",
    "Spanish",
    "Instrumental",
  )

  fun buildLanguageAwareQuery(baseQuery: String, languageFilter: String): String {
    val cleanBase = baseQuery.trim()
    val cleanLang = languageFilter.trim()
    val langSuffix =
      if (cleanLang.isBlank() || cleanLang.equals("All", ignoreCase = true)) "" else cleanLang
    return when {
      cleanBase.isNotEmpty() && langSuffix.isNotEmpty() &&
        !cleanBase.contains(langSuffix, ignoreCase = true) -> "$cleanBase $langSuffix music"
      cleanBase.isNotEmpty() -> cleanBase
      langSuffix.equals("Instrumental", ignoreCase = true) -> "top instrumental chill music mix"
      langSuffix.isNotEmpty() -> "top $langSuffix songs full audio"
      else -> "trending music official audio"
    }
  }

  suspend fun searchAndResolveTracks(
    query: String,
    languageFilter: String = "All",
    maxItems: Int = 10,
  ): List<TrackEntity> =
    withContext(Dispatchers.IO) {
      val effectiveQuery = buildLanguageAwareQuery(query, languageFilter)
      val detectedLanguage = if (languageFilter.equals("All", true)) "Multi" else languageFilter

      // 1. Try Piped Music Songs endpoint first
      for (baseUrl in pipedMirrors) {
        val pipedTracks = fetchFromPiped(baseUrl, effectiveQuery, detectedLanguage, maxItems)
        if (pipedTracks.isNotEmpty()) return@withContext pipedTracks
      }

      // 2. Fallback to Invidious JSON API
      for (baseUrl in invidiousMirrors) {
        val invTracks = fetchFromInvidious(baseUrl, effectiveQuery, detectedLanguage, maxItems)
        if (invTracks.isNotEmpty()) return@withContext invTracks
      }

      emptyList()
    }

  private suspend fun fetchFromPiped(
    baseUrl: String,
    query: String,
    language: String,
    maxItems: Int,
  ): List<TrackEntity> =
    coroutineScope {
      val encoded = URLEncoder.encode(query, "UTF-8")
      val searchJson =
        httpGet("$baseUrl/search?q=$encoded&filter=music_songs")
          ?: httpGet("$baseUrl/search?q=$encoded&filter=videos")
          ?: return@coroutineScope emptyList()

      val root = runCatching { JSONObject(searchJson) }.getOrNull() ?: return@coroutineScope emptyList()
      val items = root.optJSONArray("items") ?: return@coroutineScope emptyList()

      val candidates = mutableListOf<PipedCandidate>()
      for (i in 0 until items.length()) {
        val obj = items.optJSONObject(i) ?: continue
        val durationSec = obj.optLong("duration", 0L)
        if (durationSec < MIN_SONG_DURATION_MS / 1000L) continue
        val rawUrl = obj.optString("url")
        val videoId = extractVideoId(rawUrl) ?: continue
        val title = obj.optString("title").trim().ifEmpty { continue }
        val artist = obj.optString("uploaderName").trim().ifEmpty { "YouTube Music" }
        val thumb = obj.optString("thumbnail").trim().takeIf { it.isNotEmpty() }
        candidates.add(PipedCandidate(videoId, title, artist, durationSec, thumb))
        if (candidates.size >= maxItems) break
      }

      candidates
        .map { cand ->
          async {
            val streamDetail = httpGet("$baseUrl/streams/${cand.videoId}") ?: return@async null
            val streamObj = runCatching { JSONObject(streamDetail) }.getOrNull() ?: return@async null
            val audioStreams = streamObj.optJSONArray("audioStreams") ?: return@async null
            val bestAudioUrl = pickBestAudioUrl(audioStreams) ?: return@async null
            val durSec = streamObj.optLong("duration", cand.durationSec)
            if (durSec < MIN_SONG_DURATION_MS / 1000L) return@async null

            TrackEntity(
              id = "ytm_${cand.videoId}",
              title = cand.title.take(90),
              artist = cand.artist.take(60),
              album = "YouTube Music",
              folder = "Online • YouTube Music",
              durationMs = durSec * 1000L,
              mediaUri = bestAudioUrl,
              artworkUri = cand.thumbnail ?: "https://i.ytimg.com/vi/${cand.videoId}/hqdefault.jpg",
              isOnline = true,
              category = "YouTube Music",
              language = language,
            )
          }
        }
        .awaitAll()
        .filterNotNull()
    }

  private suspend fun fetchFromInvidious(
    baseUrl: String,
    query: String,
    language: String,
    maxItems: Int,
  ): List<TrackEntity> =
    coroutineScope {
      val encoded = URLEncoder.encode(query, "UTF-8")
      val searchJson = httpGet("$baseUrl/api/v1/search?q=$encoded&type=video") ?: return@coroutineScope emptyList()
      val arr = runCatching { JSONArray(searchJson) }.getOrNull() ?: return@coroutineScope emptyList()

      val candidates = mutableListOf<PipedCandidate>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val videoId = obj.optString("videoId").trim().ifEmpty { continue }
        val durSec = obj.optLong("lengthSeconds", 0L)
        if (durSec < MIN_SONG_DURATION_MS / 1000L) continue
        val title = obj.optString("title").trim().ifEmpty { continue }
        val artist = obj.optString("author").trim().ifEmpty { "YouTube Music" }
        val thumbs = obj.optJSONArray("videoThumbnails")
        val thumb = thumbs?.optJSONObject(0)?.optString("url")
        candidates.add(PipedCandidate(videoId, title, artist, durSec, thumb))
        if (candidates.size >= maxItems) break
      }

      candidates
        .map { cand ->
          async {
            val detailJson = httpGet("$baseUrl/api/v1/videos/${cand.videoId}") ?: return@async null
            val detailObj = runCatching { JSONObject(detailJson) }.getOrNull() ?: return@async null
            val formats = detailObj.optJSONArray("adaptiveFormats") ?: return@async null
            var bestUrl: String? = null
            var bestBitrate = -1
            for (j in 0 until formats.length()) {
              val f = formats.optJSONObject(j) ?: continue
              val type = f.optString("type").lowercase()
              if (type.startsWith("audio/")) {
                val br = f.optInt("bitrate", 0)
                val url = f.optString("url").trim()
                if (url.startsWith("http") && br > bestBitrate) {
                  bestBitrate = br
                  bestUrl = url
                }
              }
            }
            val finalUrl = bestUrl ?: return@async null
            TrackEntity(
              id = "ytm_${cand.videoId}",
              title = cand.title.take(90),
              artist = cand.artist.take(60),
              album = "YouTube Music",
              folder = "Online • YouTube Music",
              durationMs = cand.durationSec * 1000L,
              mediaUri = finalUrl,
              artworkUri = cand.thumbnail ?: "https://i.ytimg.com/vi/${cand.videoId}/hqdefault.jpg",
              isOnline = true,
              category = "YouTube Music",
              language = language,
            )
          }
        }
        .awaitAll()
        .filterNotNull()
    }

  internal fun pickBestAudioUrl(audioStreams: JSONArray): String? {
    var bestUrl: String? = null
    var bestScore = -1
    for (i in 0 until audioStreams.length()) {
      val s = audioStreams.optJSONObject(i) ?: continue
      val url = s.optString("url").trim()
      if (!url.startsWith("http")) continue
      val mime = s.optString("mimeType").lowercase()
      val bitrate = s.optInt("bitrate", 0)
      val codecBonus = if (mime.contains("mp4") || mime.contains("m4a")) 50_000 else 0
      val score = bitrate + codecBonus
      if (score > bestScore) {
        bestScore = score
        bestUrl = url
      }
    }
    return bestUrl
  }

  internal fun extractVideoId(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return null
    return when {
      trimmed.contains("v=") -> trimmed.substringAfter("v=").substringBefore("&").takeIf { it.length >= 6 }
      trimmed.contains("youtu.be/") -> trimmed.substringAfter("youtu.be/").substringBefore("?").takeIf { it.length >= 6 }
      trimmed.startsWith("/watch") -> trimmed.substringAfter("v=").substringBefore("&").takeIf { it.length >= 6 }
      trimmed.length in 8..16 && !trimmed.contains("/") -> trimmed
      else -> null
    }
  }

  private fun httpGet(url: String): String? {
    return runCatching {
      val req = Request.Builder().url(url).build()
      NetworkModule.okHttpClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        resp.body?.string()
      }
    }.getOrNull()
  }

  private data class PipedCandidate(
    val videoId: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val thumbnail: String?,
  )
}
