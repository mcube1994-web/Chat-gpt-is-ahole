package com.example.data.remote

import com.example.data.local.MIN_SONG_DURATION_MS
import com.example.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Resolves verified Official Original studio songs to full playable >= 60s audio streams
 * via YouTube Music Official Songs (Topic / VEVO / Artist Official Audio), Piped Music Songs,
 * and Invidious, rejecting fan covers, karaoke, slowed+reverb, and amateur uploads.
 */
object YouTubeMusicRepository {
  private val fastClient by lazy {
    NetworkModule.okHttpClient
      .newBuilder()
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(8, TimeUnit.SECONDS)
      .build()
  }

  private val pipedMirrors = listOf(
    "https://pipedapi.kavin.rocks",
    "https://pipedapi.adminforge.de",
    "https://pipedapi.r4fo.com",
    "https://pipedapi.darkness.services",
    "https://pipedapi.smnz.de",
  )

  private val invidiousMirrors = listOf(
    "https://inv.nadeko.net",
    "https://invidious.nerdvpn.de",
    "https://yt.artemislena.eu",
    "https://invidious.privacyredirect.com",
  )

  private data class CachedStream(val url: String, val expiresAtMs: Long)
  private val streamCache = ConcurrentHashMap<String, CachedStream>()
  private const val CACHE_TTL_MS = 90L * 60_000L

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
        !cleanBase.contains(langSuffix, ignoreCase = true) -> "$cleanBase $langSuffix official audio"
      cleanBase.isNotEmpty() -> "$cleanBase official audio"
      langSuffix.equals("Instrumental", ignoreCase = true) -> "top instrumental official audio"
      langSuffix.isNotEmpty() -> "top $langSuffix official audio"
      else -> "top hits official audio"
    }
  }

  suspend fun resolveTrackIfNeeded(track: TrackEntity): TrackEntity? =
    withContext(Dispatchers.IO) {
      val spec = OriginalMusicCatalog.parseLazyResolveUri(track.mediaUri) ?: return@withContext track
      val cacheKey = OriginalMusicCatalog.dedupeNormalizedKey(spec.title, spec.artist)
      val now = System.currentTimeMillis()
      val roomStream = track.resolvedStreamUrl
      if (!roomStream.isNullOrBlank() && roomStream.startsWith("http") &&
        now - track.resolvedStreamAt < 3L * 3_600_000L
      ) {
        return@withContext track.copy(mediaUri = roomStream)
      }
      streamCache[cacheKey]?.let { cached ->
        if (cached.expiresAtMs > now && cached.url.startsWith("http")) {
          return@withContext track.copy(mediaUri = cached.url)
        }
      }

      val resolvedUrl =
        resolveOfficialStreamForSong(
          title = spec.title,
          artist = spec.artist,
          expectedDurationSec = spec.durationSec,
          preferredVideoId = spec.videoId,
        ) ?: return@withContext null

      streamCache[cacheKey] = CachedStream(resolvedUrl, now + CACHE_TTL_MS)
      track.copy(mediaUri = resolvedUrl)
    }

  suspend fun preResolveTopTracks(
    tracks: List<TrackEntity>,
    count: Int = 3,
  ): List<TrackEntity> =
    coroutineScope {
      tracks.mapIndexed { idx, track ->
        if (idx < count && track.mediaUri.startsWith("mms://")) {
          async(Dispatchers.IO) {
            resolveTrackIfNeeded(track) ?: track
          }
        } else {
          async { track }
        }
      }.awaitAll()
    }

  /**
   * Resolves a verified catalog song (title + artist + studio duration) to its official
   * full-length studio audio stream URL. Strictly skips covers, slowed+reverb, karaoke, and live rips.
   */
  suspend fun resolveOfficialStreamForSong(
    title: String,
    artist: String,
    expectedDurationSec: Long,
    preferredVideoId: String? = null,
  ): String? =
    withContext(Dispatchers.IO) {
      if (!preferredVideoId.isNullOrBlank()) {
        fetchPlayableAudioUrlByVideoId(preferredVideoId)?.let { return@withContext it }
      }

      val candidates = mutableListOf<SongCandidate>()
      val query = "$title $artist"

      // 1. Official YouTube Music Songs search (label-provided Topic & Official Artist tracks)
      candidates.addAll(searchYtmOfficialSongs(query, title, artist, expectedDurationSec))

      // 2. Fallback to Piped music_songs filter if InnerTube returned nothing
      if (candidates.isEmpty()) {
        val qEnc = URLEncoder.encode("$title $artist official audio", "UTF-8")
        for (mirror in pipedMirrors) {
          val list = searchPipedMusicSongsOnly(mirror, qEnc, title, artist, expectedDurationSec)
          if (list.isNotEmpty()) {
            candidates.addAll(list)
            break
          }
        }
      }

      // 3. Fallback to Invidious search (filtered strictly by authenticity + studio duration)
      if (candidates.isEmpty()) {
        val qEnc = URLEncoder.encode("$title $artist official audio", "UTF-8")
        for (mirror in invidiousMirrors) {
          val list = searchInvidiousOfficialAudio(mirror, qEnc, title, artist, expectedDurationSec)
          if (list.isNotEmpty()) {
            candidates.addAll(list)
            break
          }
        }
      }

      val ranked =
        candidates
          .distinctBy { it.videoId }
          .sortedByDescending { scoreOfficialCandidate(it, title, artist, expectedDurationSec) }

      for (cand in ranked.take(3)) {
        val streamUrl = fetchPlayableAudioUrlByVideoId(cand.videoId)
        if (streamUrl != null) return@withContext streamUrl
      }
      null
    }

  suspend fun searchAndResolveTracks(
    query: String,
    languageFilter: String = "All",
    maxItems: Int = 12,
  ): List<TrackEntity> =
    withContext(Dispatchers.IO) {
      val cleanLang = if (languageFilter.equals("All", true)) "Original" else languageFilter
      val searchSongs = searchYtmOfficialSongs(buildLanguageAwareQuery(query, languageFilter), query, "", 0L)
      val out = mutableListOf<TrackEntity>()
      for (cand in searchSongs.take(maxItems)) {
        if (!OriginalMusicCatalog.isAuthenticOriginalSong(cand.title, cand.artist, durationMs = cand.durationSec * 1000L)) {
          continue
        }
        val key = OriginalMusicCatalog.dedupeNormalizedKey(cand.title, cand.artist)
        out.add(
          TrackEntity(
            id = "orig_${key.hashCode()}",
            title = cand.title.take(90),
            artist = cand.artist.take(65),
            album = "Official Release",
            folder = "Spotify Catalog • Official",
            durationMs = cand.durationSec * 1000L,
            mediaUri = OriginalMusicCatalog.buildLazyResolveUri(cand.title, cand.artist, cand.durationSec, cand.videoId),
            artworkUri = cand.thumbnail ?: "https://i.ytimg.com/vi/${cand.videoId}/hqdefault.jpg",
            isOnline = true,
            category = "YouTube Music",
            language = cleanLang,
          )
        )
      }
      preResolveTopTracks(out, count = 3)
    }

  internal fun scoreOfficialCandidate(
    cand: SongCandidate,
    expectedTitle: String,
    expectedArtist: String,
    expectedDurationSec: Long,
  ): Int {
    var score = 0
    val chan = cand.artist.lowercase()
    val title = cand.title.lowercase()
    val expArtist = expectedArtist.lowercase().substringBefore(",").trim()
    val expTitle = expectedTitle.lowercase().trim()

    if (chan.endsWith("- topic") || cand.fromYtmSongsFilter) score += 120
    if (chan.contains("vevo")) score += 90
    if (title.contains("official audio") || title.contains("audio")) score += 40
    if (expArtist.isNotBlank() && (chan.contains(expArtist) || title.contains(expArtist))) score += 60
    if (expTitle.isNotBlank() && title.contains(expTitle)) score += 50
    if (title.contains("official video") || title.contains("music video")) score -= 25

    if (expectedDurationSec >= 60L && cand.durationSec > 0L) {
      val diff = kotlin.math.abs(cand.durationSec - expectedDurationSec).toInt()
      score += (30 - diff).coerceAtLeast(-40)
    }
    return score
  }

  private fun searchYtmOfficialSongs(
    query: String,
    expectedTitle: String,
    expectedArtist: String,
    expectedDurationSec: Long,
  ): List<SongCandidate> {
    return runCatching {
      val payload =
        JSONObject().apply {
          put(
            "context",
            JSONObject().apply {
              put(
                "client",
                JSONObject().apply {
                  put("clientName", "WEB_REMIX")
                  put("clientVersion", "1.20241127.01.00")
                  put("hl", "en")
                  put("gl", "US")
                },
              )
            },
          )
          put("query", query)
          // Filter strictly to official YouTube Music "Songs" shelf
          put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV")
        }

      val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
      val req =
        Request.Builder()
          .url("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
          .post(body)
          .header("Origin", "https://music.youtube.com")
          .header("Referer", "https://music.youtube.com/")
          .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
          .build()

      val raw =
        fastClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) null else resp.body?.string()
        } ?: return@runCatching emptyList()

      parseYtmSongsSearchJson(raw, expectedTitle, expectedArtist, expectedDurationSec)
    }.getOrDefault(emptyList())
  }

  internal fun parseYtmSongsSearchJson(
    rawJson: String,
    expectedTitle: String,
    expectedArtist: String,
    expectedDurationSec: Long,
  ): List<SongCandidate> {
    val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
    val results = mutableListOf<SongCandidate>()

    fun walkRenderers(node: Any?) {
      when (node) {
        is JSONObject -> {
          val renderer = node.optJSONObject("musicResponsiveListItemRenderer")
          if (renderer != null) {
            extractCandidateFromYtmRenderer(renderer)?.let { cand ->
              val isOrig =
                if (expectedTitle.isBlank()) {
                  OriginalMusicCatalog.isAuthenticOriginalSong(
                    cand.title,
                    cand.artist,
                    durationMs = cand.durationSec * 1000L,
                  )
                } else {
                  OriginalMusicCatalog.isCandidateStreamAuthentic(
                    candidateTitle = cand.title,
                    candidateChannel = cand.artist,
                    candidateDurationSec = cand.durationSec,
                    expectedTitle = expectedTitle,
                    expectedArtist = expectedArtist,
                    expectedDurationSec = expectedDurationSec,
                  )
                }
              if (isOrig) results.add(cand)
            }
          } else {
            val keys = node.keys()
            while (keys.hasNext()) {
              walkRenderers(node.opt(keys.next()))
            }
          }
        }
        is JSONArray -> {
          for (i in 0 until node.length()) {
            walkRenderers(node.opt(i))
          }
        }
      }
    }

    walkRenderers(root)
    return results
  }

  private fun extractCandidateFromYtmRenderer(renderer: JSONObject): SongCandidate? {
    val videoId =
      renderer.optJSONObject("playlistItemData")?.optString("videoId")?.trim()
        ?: renderer.optJSONObject("overlay")
          ?.optJSONObject("musicItemThumbnailOverlayRenderer")
          ?.optJSONObject("content")
          ?.optJSONObject("musicPlayButtonRenderer")
          ?.optJSONObject("playNavigationEndpoint")
          ?.optJSONObject("watchEndpoint")
          ?.optString("videoId")?.trim()
        ?: return null

    if (videoId.length < 6) return null

    val flexCols = renderer.optJSONArray("flexColumns") ?: return null
    val title =
      flexCols.optJSONObject(0)
        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
        ?.optJSONObject("text")
        ?.optJSONArray("runs")
        ?.optJSONObject(0)
        ?.optString("text")?.trim()
        ?.takeIf { it.isNotEmpty() } ?: return null

    val secondRuns =
      flexCols.optJSONObject(1)
        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
        ?.optJSONObject("text")
        ?.optJSONArray("runs")

    var artist = ""
    var durationSec = 0L
    if (secondRuns != null) {
      for (i in 0 until secondRuns.length()) {
        val txt = secondRuns.optJSONObject(i)?.optString("text")?.trim().orEmpty()
        if (txt.isBlank() || txt == "•") continue
        val parsedDur = parseDurationSeconds(txt)
        if (parsedDur > 0L) {
          durationSec = parsedDur
        } else if (artist.isBlank() && !txt.equals("Song", true) && !txt.equals("Video", true)) {
          artist = txt
        }
      }
    }
    if (durationSec in 1L until (MIN_SONG_DURATION_MS / 1000L)) return null
    if (durationSec == 0L) durationSec = 200L

    val thumb =
      renderer.optJSONObject("thumbnail")
        ?.optJSONObject("musicThumbnailRenderer")
        ?.optJSONObject("thumbnail")
        ?.optJSONArray("thumbnails")
        ?.let { arr -> arr.optJSONObject(arr.length() - 1)?.optString("url") }

    return SongCandidate(
      videoId = videoId,
      title = title,
      artist = artist.ifBlank { "Official Artist" },
      durationSec = durationSec,
      thumbnail = thumb,
      fromYtmSongsFilter = true,
    )
  }

  private fun searchPipedMusicSongsOnly(
    baseUrl: String,
    encodedQuery: String,
    expectedTitle: String,
    expectedArtist: String,
    expectedDurationSec: Long,
  ): List<SongCandidate> {
    val searchJson = httpGet("$baseUrl/search?q=$encodedQuery&filter=music_songs") ?: return emptyList()
    val root = runCatching { JSONObject(searchJson) }.getOrNull() ?: return emptyList()
    val items = root.optJSONArray("items") ?: return emptyList()
    val candidates = mutableListOf<SongCandidate>()
    for (i in 0 until items.length()) {
      val obj = items.optJSONObject(i) ?: continue
      val durationSec = obj.optLong("duration", 0L)
      val rawUrl = obj.optString("url")
      val videoId = extractVideoId(rawUrl) ?: continue
      val title = obj.optString("title").trim().ifEmpty { continue }
      val channel = obj.optString("uploaderName").trim().ifEmpty { "Artist" }
      if (!OriginalMusicCatalog.isCandidateStreamAuthentic(
          candidateTitle = title,
          candidateChannel = channel,
          candidateDurationSec = durationSec,
          expectedTitle = expectedTitle,
          expectedArtist = expectedArtist,
          expectedDurationSec = expectedDurationSec,
        )
      ) {
        continue
      }
      val thumb = obj.optString("thumbnail").trim().takeIf { it.isNotEmpty() }
      candidates.add(SongCandidate(videoId, title, channel, durationSec, thumb, fromYtmSongsFilter = true))
    }
    return candidates
  }

  private fun searchInvidiousOfficialAudio(
    baseUrl: String,
    encodedQuery: String,
    expectedTitle: String,
    expectedArtist: String,
    expectedDurationSec: Long,
  ): List<SongCandidate> {
    val searchJson = httpGet("$baseUrl/api/v1/search?q=$encodedQuery&type=video") ?: return emptyList()
    val arr = runCatching { JSONArray(searchJson) }.getOrNull() ?: return emptyList()
    val candidates = mutableListOf<SongCandidate>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val videoId = obj.optString("videoId").trim().ifEmpty { continue }
      val durSec = obj.optLong("lengthSeconds", 0L)
      val title = obj.optString("title").trim().ifEmpty { continue }
      val channel = obj.optString("author").trim().ifEmpty { "Artist" }
      if (!OriginalMusicCatalog.isCandidateStreamAuthentic(
          candidateTitle = title,
          candidateChannel = channel,
          candidateDurationSec = durSec,
          expectedTitle = expectedTitle,
          expectedArtist = expectedArtist,
          expectedDurationSec = expectedDurationSec,
        )
      ) {
        continue
      }
      val thumbs = obj.optJSONArray("videoThumbnails")
      val thumb = thumbs?.optJSONObject(0)?.optString("url")
      candidates.add(SongCandidate(videoId, title, channel, durSec, thumb, fromYtmSongsFilter = false))
    }
    return candidates
  }

  private fun fetchPlayableAudioUrlByVideoId(videoId: String): String? {
    // 1. Try YouTube InnerTube IOS/ANDROID_VR direct player first (fast, official audio CDN)
    fetchInnerTubeDirectAudioUrl(videoId)?.let { return it }

    // 2. Try Piped mirrors
    for (mirror in pipedMirrors) {
      val streamDetail = httpGet("$mirror/streams/$videoId") ?: continue
      val streamObj = runCatching { JSONObject(streamDetail) }.getOrNull() ?: continue
      val audioStreams = streamObj.optJSONArray("audioStreams") ?: continue
      val best = pickBestAudioUrl(audioStreams)
      if (best != null) return best
    }

    // 3. Try Invidious mirrors
    for (mirror in invidiousMirrors) {
      val detailJson = httpGet("$mirror/api/v1/videos/$videoId") ?: continue
      val detailObj = runCatching { JSONObject(detailJson) }.getOrNull() ?: continue
      val formats = detailObj.optJSONArray("adaptiveFormats") ?: continue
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
      if (bestUrl != null) return bestUrl
    }
    return null
  }

  private fun fetchInnerTubeDirectAudioUrl(videoId: String): String? {
    val clients = listOf(
      Triple("IOS", "19.29.1", "com.google.ios.youtube/19.29.1 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)"),
      Triple("ANDROID_VR", "1.60.19", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"),
    )
    for ((clientName, clientVersion, userAgent) in clients) {
      val url =
        runCatching {
          val payload =
            JSONObject().apply {
              put(
                "context",
                JSONObject().apply {
                  put(
                    "client",
                    JSONObject().apply {
                      put("clientName", clientName)
                      put("clientVersion", clientVersion)
                      put("hl", "en")
                      put("gl", "US")
                    },
                  )
                },
              )
              put("videoId", videoId)
              put("contentCheckOk", true)
              put("racyCheckOk", true)
            }
          val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
          val req =
            Request.Builder()
              .url("https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false")
              .post(body)
              .header("User-Agent", userAgent)
              .build()
          val raw =
            fastClient.newCall(req).execute().use { resp ->
              if (!resp.isSuccessful) null else resp.body?.string()
            } ?: return@runCatching null
          val root = JSONObject(raw)
          val status = root.optJSONObject("playabilityStatus")?.optString("status")
          if (status != null && status != "OK") return@runCatching null
          val adaptive =
            root.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats")
              ?: return@runCatching null
          var bestUrl: String? = null
          var bestScore = -1
          for (i in 0 until adaptive.length()) {
            val f = adaptive.optJSONObject(i) ?: continue
            val mime = f.optString("mimeType").lowercase()
            if (!mime.startsWith("audio/")) continue
            val direct = f.optString("url").trim()
            if (!direct.startsWith("http")) continue
            val bitrate = f.optInt("bitrate", 0)
            val bonus = if (mime.contains("mp4") || mime.contains("m4a")) 50_000 else 0
            val score = bitrate + bonus
            if (score > bestScore) {
              bestScore = score
              bestUrl = direct
            }
          }
          bestUrl
        }.getOrNull()
      if (url != null) return url
    }
    return null
  }

  internal fun parseDurationSeconds(text: String): Long {
    val clean = text.trim()
    val parts = clean.split(":").mapNotNull { it.trim().toLongOrNull() }
    return when (parts.size) {
      2 -> parts[0] * 60L + parts[1]
      3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
      else -> 0L
    }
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
      fastClient.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        resp.body?.string()
      }
    }.getOrNull()
  }

  internal data class SongCandidate(
    val videoId: String,
    val title: String,
    val artist: String,
    val durationSec: Long,
    val thumbnail: String?,
    val fromYtmSongsFilter: Boolean = false,
  )
}
