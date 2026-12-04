package com.example.media

data class SubtitleCue(
  val startMs: Long,
  val endMs: Long,
  val text: String,
)

/**
 * Pure Kotlin .SRT and .VTT subtitle parser for MX Pro Video Player.
 */
object SrtSubtitleParser {
  private val TIMESTAMP_REGEX =
    Regex("""(\d{1,2}:)?\d{2}:\d{2}[,.]\d{3}\s*-->\s*(\d{1,2}:)?\d{2}:\d{2}[,.]\d{3}""")

  fun parseSubtitles(raw: String): List<SubtitleCue> {
    if (raw.isBlank()) return emptyList()
    val normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
    val blocks = normalized.split(Regex("\n{2,}"))
    val cues = mutableListOf<SubtitleCue>()

    for (block in blocks) {
      val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
      if (lines.isEmpty()) continue
      val timeLineIdx = lines.indexOfFirst { TIMESTAMP_REGEX.containsMatchIn(it) }
      if (timeLineIdx < 0) continue

      val timeLine = lines[timeLineIdx]
      val parts = timeLine.split("-->")
      if (parts.size < 2) continue
      val startMs = parseTimestampMs(parts[0].trim())
      val endMs = parseTimestampMs(parts[1].trim().substringBefore(" "))
      if (endMs <= startMs) continue

      val text =
        lines
          .drop(timeLineIdx + 1)
          .joinToString("\n")
          .replace(Regex("<[^>]+>"), "")
          .trim()
      if (text.isNotEmpty()) {
        cues.add(SubtitleCue(startMs = startMs, endMs = endMs, text = text))
      }
    }
    return cues.sortedBy { it.startMs }
  }

  fun activeCueAt(cues: List<SubtitleCue>, positionMs: Long): SubtitleCue? {
    if (cues.isEmpty()) return null
    return cues.firstOrNull { positionMs in it.startMs..it.endMs }
  }

  internal fun parseTimestampMs(token: String): Long {
    val clean = token.replace(',', '.').trim()
    val mainAndMs = clean.split('.')
    val hms = mainAndMs.getOrNull(0)?.split(':').orEmpty()
    val ms = mainAndMs.getOrNull(1)?.take(3)?.padEnd(3, '0')?.toLongOrNull() ?: 0L
    val seconds: Long
    val minutes: Long
    val hours: Long
    when (hms.size) {
      3 -> {
        hours = hms[0].toLongOrNull() ?: 0L
        minutes = hms[1].toLongOrNull() ?: 0L
        seconds = hms[2].toLongOrNull() ?: 0L
      }
      2 -> {
        hours = 0L
        minutes = hms[0].toLongOrNull() ?: 0L
        seconds = hms[1].toLongOrNull() ?: 0L
      }
      else -> return 0L
    }
    return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L + ms
  }
}
