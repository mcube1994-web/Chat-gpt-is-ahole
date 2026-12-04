package com.example.media

import com.example.data.local.TrackEntity
import org.json.JSONArray
import org.json.JSONObject

data class JsonPlaybackCommand(
  val tracks: List<TrackEntity>,
  val visualizerSceneIndex: Int? = null,
  val openHandsFreeMode: Boolean = false,
  val touchLockOnOpen: Boolean = false,
  val announceOnPlay: Boolean = false,
  val scenicIndex: Int? = null,
  val weatherCondition: String? = null,
  val autoTimeWeather: Boolean? = null,
)

/**
 * Parses and exports JSON song payloads and hands-free lock-screen playlists.
 * Supports single track objects, top-level arrays, or wrapper objects with "songs"/"tracks"/"queue".
 */
object JsonSongParser {
  private val ALLOWED_SCHEMES = setOf("http", "https", "content", "file")
  private val VALID_WEATHER = setOf("Clear", "Hot", "Summer", "Cold", "Rainy", "Storm", "Snow", "Cloudy", "Windy")

  fun parseJson(rawJson: String): Result<JsonPlaybackCommand> =
    runCatching {
      val trimmed = rawJson.trim()
      if (trimmed.isEmpty()) error("JSON is empty")

      var visualizerScene: Int? = null
      var handsFree = false
      var touchLock = false
      var announceTrack = false
      var scenicIdx: Int? = null
      var weather: String? = null
      var autoTimeWeather: Boolean? = null
      val parsedTracks = mutableListOf<TrackEntity>()

      if (trimmed.startsWith("[")) {
        val arr = JSONArray(trimmed)
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          parseTrackObject(obj, i)?.let(parsedTracks::add)
        }
      } else {
        val root = JSONObject(trimmed)
        visualizerScene = root.optInt("visualizer", -1).takeIf { it in 0..14 }
          ?: root.optInt("scene", -1).takeIf { it in 0..14 }
        handsFree = root.optBoolean("handsFree", false) || root.optBoolean("lockScreen", false)
        touchLock = root.optBoolean("touchLock", false) || root.optBoolean("locked", false)
        announceTrack = root.optBoolean("announceTrack", false) || root.optBoolean("speak", false)
        scenicIdx = root.optInt("scenic", -1).takeIf { it in 0..14 }
          ?: root.optInt("gif", -1).takeIf { it in 0..14 }

        val rawWeather = root.optString("weather").trim()
        if (rawWeather.isNotEmpty()) {
          weather = VALID_WEATHER.firstOrNull { it.equals(rawWeather, ignoreCase = true) }
        }
        if (root.has("autoTimeWeather")) {
          autoTimeWeather = root.optBoolean("autoTimeWeather", true)
        }

        val arrayNode =
          root.optJSONArray("songs")
            ?: root.optJSONArray("tracks")
            ?: root.optJSONArray("queue")
            ?: root.optJSONArray("playlist")

        if (arrayNode != null) {
          for (i in 0 until arrayNode.length()) {
            val obj = arrayNode.optJSONObject(i) ?: continue
            parseTrackObject(obj, i)?.let(parsedTracks::add)
          }
        } else {
          parseTrackObject(root, 0)?.let(parsedTracks::add)
        }
      }

      if (parsedTracks.isEmpty()) {
        error("No playable song with a valid audio URL ('url' / 'streamUrl' / 'mediaUri') found in JSON")
      }

      JsonPlaybackCommand(
        tracks = parsedTracks,
        visualizerSceneIndex = visualizerScene,
        openHandsFreeMode = handsFree || touchLock,
        touchLockOnOpen = touchLock,
        announceOnPlay = announceTrack,
        scenicIndex = scenicIdx,
        weatherCondition = weather,
        autoTimeWeather = autoTimeWeather,
      )
    }

  private fun parseTrackObject(obj: JSONObject, idx: Int): TrackEntity? {
    val rawUrl =
      listOf("url", "streamUrl", "mediaUri", "audioUrl", "src", "uri")
        .firstNotNullOfOrNull { key -> obj.optString(key).trim().takeIf { it.isNotEmpty() } }
        ?: return null

    val scheme = rawUrl.substringBefore(":", "").lowercase()
    if (scheme !in ALLOWED_SCHEMES) return null

    val title =
      listOf("title", "name", "song", "track")
        .firstNotNullOfOrNull { key -> obj.optString(key).trim().takeIf { it.isNotEmpty() } }
        ?: "JSON Track ${idx + 1}"

    val artist = obj.optString("artist").trim().ifEmpty { "JSON Audio Stream" }
    val album = obj.optString("album").trim().ifEmpty { "Hands-Free JSON" }
    val artwork =
      listOf("artwork", "artworkUri", "cover", "thumbnail")
        .firstNotNullOfOrNull { key -> obj.optString(key).trim().takeIf { it.isNotEmpty() } }
    val durationSec = obj.optLong("durationSec", 0L).coerceAtLeast(0L)
    val durationMs = obj.optLong("durationMs", durationSec * 1000L).coerceAtLeast(0L)
    if (durationMs in 1L until com.example.data.local.MIN_SONG_DURATION_MS) return null
    val id = obj.optString("id").trim().ifEmpty { "json_${rawUrl.hashCode()}_$idx" }

    return TrackEntity(
      id = id,
      title = title.take(100),
      artist = artist.take(80),
      album = album.take(80),
      folder = "JSON Play",
      durationMs = durationMs,
      mediaUri = rawUrl,
      artworkUri = artwork,
      isOnline = scheme == "http" || scheme == "https",
      category = "JSON",
      language = obj.optString("language").trim().ifEmpty { "Multi" },
    )
  }

  fun exportQueueToJson(
    tracks: List<TrackEntity>,
    visualizerSceneIndex: Int = 1,
    handsFreeMode: Boolean = true,
    weatherCondition: String = "Clear",
  ): String {
    val root = JSONObject()
    root.put("handsFree", handsFreeMode)
    root.put("touchLock", false)
    root.put("announceTrack", true)
    root.put("autoTimeWeather", true)
    root.put("weather", weatherCondition)
    root.put("visualizer", visualizerSceneIndex.coerceIn(0, 14))
    val arr = JSONArray()
    tracks.forEach { t ->
      val item = JSONObject()
      item.put("id", t.id)
      item.put("title", t.title)
      item.put("artist", t.artist)
      item.put("album", t.album)
      item.put("url", t.mediaUri)
      if (!t.artworkUri.isNullOrBlank()) item.put("artwork", t.artworkUri)
      if (t.durationMs > 0L) item.put("durationMs", t.durationMs)
      arr.put(item)
    }
    root.put("songs", arr)
    return root.toString(2)
  }

  fun samplePlayableJson(currentQueue: List<TrackEntity> = emptyList()): String {
    if (currentQueue.isNotEmpty()) {
      return exportQueueToJson(currentQueue.take(5), visualizerSceneIndex = 1, handsFreeMode = true)
    }
    return lockScreenHandsFreePresetJson()
  }

  fun lockScreenHandsFreePresetJson(): String {
    return """
      {
        "handsFree": true,
        "touchLock": false,
        "announceTrack": true,
        "autoTimeWeather": true,
        "weather": "Clear",
        "visualizer": 1,
        "songs": [
          {
            "title": "Sample Open-Access Synth Track",
            "artist": "Archive.org Audio",
            "album": "Hands-Free JSON Mix",
            "url": "https://archive.org/download/testmp3testfile/mpthreetest.mp3"
          }
        ]
      }
    """.trimIndent()
  }
}
