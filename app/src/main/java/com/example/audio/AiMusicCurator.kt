package com.example.audio

import com.example.data.local.MIN_SONG_DURATION_MS
import com.example.data.local.TrackEntity

enum class ShuffleMode(val label: String) {
  OFF("Sequential"),
  NORMAL("Normal Shuffle"),
  AI_SMART("AI Shuffle"),
}

/**
 * Dual-mode Shuffle & Personalized Song Discovery Engine:
 * - Normal Shuffle: uniform unbiased randomization across the library + online pool.
 * - AI Shuffle: scores songs by user listening affinity (favorites, play counts, recency,
 *   loved artists, languages, categories) so every auto-next track matches what the user loves.
 */
object AiMusicCurator {
  fun suggestLovedTracks(
    allTracks: List<TrackEntity>,
    currentTrack: TrackEntity? = null,
    limit: Int = 20,
  ): List<TrackEntity> {
    val eligible =
      allTracks
        .filter { it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS }
        .distinctBy { it.id }

    if (eligible.isEmpty()) return emptyList()

    val favoriteArtists = mutableSetOf<String>()
    val favoriteLangs = mutableSetOf<String>()
    val favoriteCategories = mutableSetOf<String>()
    val artistPlays = mutableMapOf<String, Int>()
    val langPlays = mutableMapOf<String, Int>()

    for (t in eligible) {
      val art = t.artist.trim().lowercase()
      val lang = t.language.trim().lowercase()
      val cat = t.category.trim().lowercase()
      if (t.isFavorite) {
        if (art.isNotBlank() && art != "unknown artist") favoriteArtists += art
        if (lang.isNotBlank() && lang != "multi") favoriteLangs += lang
        if (cat.isNotBlank()) favoriteCategories += cat
      }
      if (t.playCount > 0) {
        if (art.isNotBlank() && art != "unknown artist") {
          artistPlays[art] = (artistPlays[art] ?: 0) + t.playCount
        }
        if (lang.isNotBlank() && lang != "multi") {
          langPlays[lang] = (langPlays[lang] ?: 0) + t.playCount
        }
      }
    }

    val curArtist = currentTrack?.artist?.trim()?.lowercase().orEmpty()
    val curLang = currentTrack?.language?.trim()?.lowercase().orEmpty()
    val curCategory = currentTrack?.category?.trim()?.lowercase().orEmpty()
    val now = System.currentTimeMillis()

    return eligible
      .sortedByDescending { track ->
        var score = 0.0
        val art = track.artist.trim().lowercase()
        val lang = track.language.trim().lowercase()
        val cat = track.category.trim().lowercase()

        if (track.isFavorite) score += 48.0
        score += (track.playCount.coerceAtMost(25) * 6.5)

        if (track.lastPlayedAt > 0L) {
          val ageHours = ((now - track.lastPlayedAt).coerceAtLeast(0L) / 3_600_000.0)
          // Reward tracks played previously, slightly avoid repeating a track played seconds ago
          score += if (ageHours < 0.08) 4.0 else 18.0 / (1.0 + ageHours * 0.15)
        }

        if (art in favoriteArtists) score += 32.0
        score += ((artistPlays[art] ?: 0).coerceAtMost(15) * 3.0)

        if (lang in favoriteLangs) score += 20.0
        score += ((langPlays[lang] ?: 0).coerceAtMost(20) * 1.5)

        if (cat in favoriteCategories) score += 14.0

        // Vibe continuity with active track
        if (curArtist.isNotBlank() && art == curArtist) score += 16.0
        if (curLang.isNotBlank() && curLang != "multi" && lang == curLang) score += 12.0
        if (curCategory.isNotBlank() && cat == curCategory) score += 8.0

        // Penalize exact currently-playing track so Up Next always moves smoothly forward
        if (track.id == currentTrack?.id) score -= 500.0

        // Tiny deterministic tie-breaker
        score += ((track.id.hashCode() and 0xFF) / 255.0) * 1.5
        score
      }
      .take(limit)
  }

  /**
   * Builds the guaranteed ready-to-play upcoming sequence starting after [currentTrack].
   * Always returns at least one ready track if any playable track exists so playback never stalls.
   */
  fun buildUpcomingOrder(
    remainingInQueue: List<TrackEntity>,
    shuffleMode: ShuffleMode,
    currentTrack: TrackEntity?,
    allKnownPool: List<TrackEntity>,
  ): List<TrackEntity> {
    val cleanRemaining =
      remainingInQueue
        .filter { it.id != currentTrack?.id && (it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS) }
        .distinctBy { it.id }

    val cleanPool =
      allKnownPool
        .filter { it.id != currentTrack?.id && (it.durationMs == 0L || it.durationMs >= MIN_SONG_DURATION_MS) }
        .distinctBy { it.id }

    return when (shuffleMode) {
      ShuffleMode.NORMAL -> {
        val shuffledRemaining = cleanRemaining.shuffled()
        val extras = cleanPool.filter { p -> shuffledRemaining.none { it.id == p.id } }.shuffled().take(15)
        val combined = shuffledRemaining + extras
        if (combined.isNotEmpty()) combined else listOfNotNull(currentTrack)
      }

      ShuffleMode.AI_SMART -> {
        val candidatePool = (cleanRemaining + cleanPool).distinctBy { it.id }
        val aiRanked = suggestLovedTracks(candidatePool, currentTrack = currentTrack, limit = 30)
        if (aiRanked.isNotEmpty()) aiRanked else listOfNotNull(currentTrack)
      }

      ShuffleMode.OFF -> {
        val extras = cleanPool.filter { p -> cleanRemaining.none { it.id == p.id } }.take(12)
        val combined = cleanRemaining + extras
        if (combined.isNotEmpty()) combined else listOfNotNull(currentTrack)
      }
    }
  }
}
