package com.example.juno

sealed interface JunoIntent {
  data object WakeOnly : JunoIntent
  data object PlayMusic : JunoIntent
  data object PlayOfflineMusic : JunoIntent
  data class PlaySearch(val query: String) : JunoIntent
  data class SearchMusic(val query: String) : JunoIntent
  data object Pause : JunoIntent
  data object Resume : JunoIntent
  data object NextSong : JunoIntent
  data object PreviousSong : JunoIntent
  data object VolumeUp : JunoIntent
  data object VolumeDown : JunoIntent
  data object VolumeMute : JunoIntent
  data object OpenEqualizer : JunoIntent
  data object OpenVideos : JunoIntent
  data object OpenOfflineLibrary : JunoIntent
  data object OpenOnlineLibrary : JunoIntent
  data object OpenVisualizer : JunoIntent
  data object OpenHandsFree : JunoIntent
  data object OpenBooks : JunoIntent
  data object OpenAudiobooks : JunoIntent
  data object OpenSettings : JunoIntent
  data object GoHome : JunoIntent
  data object GoToSleep : JunoIntent
  data object StopListening : JunoIntent
  data class Unknown(val rawText: String) : JunoIntent
}

data class JunoParsedResult(
  val hasWakeWord: Boolean,
  val commandText: String,
  val intent: JunoIntent,
  val detectedLanguage: String, // "bn", "hi", or "en"
)

/**
 * Multilingual intent parser for "Hey Juno" supporting Bengali, Hindi, and English
 * (native scripts + Banglish/Hinglish/English spoken transcriptions).
 */
object JunoCommandParser {
  private val WAKE_PREFIXES = listOf(
    "hey juno", "hi juno", "ok juno", "okay juno", "hello juno",
    "hey zuno", "ok zuno",
    "hey mike", "hi mike", "ok mike", "okay mike", "hello mike",
    "হে জুনো", "হাই জুনো", "ওকে জুনো", "হ্যালো জুনো",
    "হে মাইক", "হাই মাইক", "ওকে মাইক", "হ্যালো মাইক",
    "हे जूनो", "हाय जूनो", "ओके जूनो", "हेलो जूनो",
    "हे माइक", "हाय माइक", "ओके माइक", "हेलो माइक",
  )

  fun detectLanguage(text: String): String {
    if (text.any { it in '\u0980'..'\u09FF' }) return "bn"
    if (text.any { it in '\u0900'..'\u097F' }) return "hi"
    val lower = text.lowercase()
    return when {
      listOf("chalao", "thamao", "kholo", "porer", "ager", "barao", "komao", "gan").any { it in lower } -> "bn"
      listOf("bajao", "roko", "agla", "pichla", "badhao", "kam karo", "gaana").any { it in lower } -> "hi"
      else -> "en"
    }
  }

  fun containsWakeWord(raw: String): Boolean {
    val norm = normalize(raw)
    return WAKE_PREFIXES.any { prefix ->
      norm == prefix || norm.startsWith("$prefix ") || norm.startsWith("$prefix,")
    } ||
      listOf("hey juno", "ok juno", "hey mike", "ok mike").any { phrase ->
        " $norm ".contains(" $phrase ")
      }
  }

  fun parse(rawInput: String): JunoParsedResult {
    val cleaned = rawInput.trim()
    val detectedLang = detectLanguage(cleaned)
    val norm = normalize(cleaned)
    var hasWake = false
    var cmd = cleaned

    for (prefix in WAKE_PREFIXES) {
      val normPrefix = prefix.lowercase()
      if (norm == normPrefix) {
        hasWake = true
        cmd = ""
        break
      } else if (norm.startsWith("$normPrefix ") || norm.startsWith("$normPrefix,") || norm.startsWith("$normPrefix:")) {
        hasWake = true
        val idx = cleaned.lowercase().indexOf(normPrefix)
        cmd =
          if (idx >= 0) cleaned.substring(idx + normPrefix.length).trimStart(' ', ',', ':', '.', '!', '-', '।')
          else norm.removePrefix(normPrefix).trim()
        break
      }
    }

    if (!hasWake) {
      for (phrase in listOf("hey juno", "ok juno", "hey mike", "ok mike")) {
        val idx = norm.indexOf(phrase)
        if (idx >= 0 && (idx == 0 || norm[idx - 1] == ' ')) {
          hasWake = true
          val rawIdx = cleaned.lowercase().indexOf(phrase)
          cmd =
            if (rawIdx >= 0) cleaned.substring(rawIdx + phrase.length).trimStart(' ', ',', ':', '.', '!', '-', '।')
            else norm.substring(idx + phrase.length).trim()
          break
        }
      }
    }

    if (cmd.isBlank()) {
      val intent = if (hasWake) JunoIntent.WakeOnly else JunoIntent.Unknown(cleaned)
      return JunoParsedResult(hasWake, "", intent, detectedLang)
    }

    val lc = normalize(cmd)
    val intent = classifyCommand(lc, cmd)
    return JunoParsedResult(hasWake, cmd, intent, detectedLang)
  }

  private fun classifyCommand(lc: String, originalCmd: String): JunoIntent {
    // 1. Sleep / Stop listening / microphone control
    if (matchesAny(
        lc,
        "go to sleep", "sleep juno", "sleep mike", "go sleep", "sleep now", "sleep",
        "ঘুমাও", "সো যাও", "सो जाओ", "स्लीप",
      )
    ) {
      return JunoIntent.GoToSleep
    }

    if (matchesAny(
        lc,
        "stop listening", "stop mic", "mic off", "turn off mic", "turn off juno",
        "শোনা বন্ধ", "শোনা বন্ধ করো", "মাইক্রোফোন বন্ধ", "মাইক্রোফোন শোনা বন্ধ", "বন্ধ করো",
        "सुनना बंद", "सुनना बंद करो", "माइक बंद", "बंद करो",
      )
    ) {
      return JunoIntent.StopListening
    }

    // 2. Navigation / Open Screens
    if (matchesAny(
        lc,
        "open equalizer", "show equalizer", "equalizer", "open eq",
        "ইকুয়ালাইজার খোলো", "ইকুয়ালাইজার", "equalizer kholo",
        "इक्वलाइज़र खोलो", "इक्वलाइजर खोलो", "इक्वलाइज़र", "इक्वलाइजर",
      )
    ) {
      return JunoIntent.OpenEqualizer
    }

    if (matchesAny(
        lc,
        "open my videos", "open videos", "open video player", "video player", "open movies", "my videos", "videos", "movies",
        "ভিডিও খোলো", "ভিডিও প্লেয়ার", "ভিডিও লাইব্রেরি", "আমার ভিডিও", "মুভি খোলো", "ভিডিও",
        "वीडियो खोलो", "वीडियो प्लेयर", "वीडियो लाइब्रेरी", "मेरे वीडियो", "वीडियो", "video kholo",
      )
    ) {
      return JunoIntent.OpenVideos
    }

    if (matchesAny(
        lc,
        "open visualizer", "show visualizer", "visualizer",
        "ভিজুয়ালাইজার খোলো", "ভিজুয়ালাইজার", "विजुअलाइज़र खोलो", "विजुअलाइजर खोलो", "विजुअलाइजर",
      )
    ) {
      return JunoIntent.OpenVisualizer
    }

    if (matchesAny(
        lc,
        "hands free", "hands-free", "handfree", "hand free", "open hands free",
        "hands free mode", "handfree mode", "start hands free", "enable hands free",
        "lock screen mode",
        "হ্যান্ডস ফ্রি", "লক স্ক্রিন", "हैंड्स फ्री", "लॉक स्क्रीन",
      )
    ) {
      return JunoIntent.OpenHandsFree
    }

    if (matchesAny(
        lc,
        "open my library", "open library", "open offline music", "offline library", "music library",
        "লাইব্রেরি খোলো", "অফলাইন লাইব্রেরি", "মিউজিক লাইব্রেরি", "लाइब्रेरी खोलो", "ऑफलाइन लाइब्रेरी",
      )
    ) {
      return JunoIntent.OpenOfflineLibrary
    }

    if (matchesAny(
        lc,
        "open online music", "online music", "অনলাইন মিউজিক", "অনলাইন মিউজিক খোলো", "ऑनलाइन म्यूजिक खोलो", "ऑनलाइन म्यूजिक",
      )
    ) {
      return JunoIntent.OpenOnlineLibrary
    }

    if (matchesAny(
        lc,
        "open audiobooks", "audiobooks", "অডিওবুক খোলো", "অডিওবুক", "ऑडियोबुक खोलो", "ऑडियोबुक",
      )
    ) {
      return JunoIntent.OpenAudiobooks
    }

    if (matchesAny(
        lc,
        "open books", "open ebooks", "ebooks", "বই খোলো", "ইবুক খোলো", "किताबें खोलो", "इबुक खोलो",
      )
    ) {
      return JunoIntent.OpenBooks
    }

    if (matchesAny(
        lc,
        "open settings", "settings", "সেটিংস খোলো", "সেটিংস", "सेटिंग्स खोलो", "सेटिंग्स",
      )
    ) {
      return JunoIntent.OpenSettings
    }

    if (matchesAny(
        lc,
        "go home", "open home", "mms home", "back home", "home",
        "হোমে যাও", "হোম খোলো", "হোম", "होम जाओ", "होम खोलो", "होम", "home jao",
      )
    ) {
      return JunoIntent.GoHome
    }

    // 3. Volume Controls
    if (matchesAny(
        lc,
        "volume up", "increase volume", "turn up volume", "louder", "sound up",
        "ভলিউম বাড়াও", "আওয়াজ বাড়াও", "সাউন্ড বাড়াও", "volume barao", "awaz barao",
        "वॉल्यूम बढ़ाओ", "आवाज बढ़ाओ", "आवाज़ बढ़ाओ", "साउंड बढ़ाओ", "volume badhao", "awaz badhao",
      )
    ) {
      return JunoIntent.VolumeUp
    }

    if (matchesAny(
        lc,
        "volume down", "decrease volume", "turn down volume", "lower volume", "quieter", "sound down",
        "ভলিউম কমাও", "আওয়াজ কমাও", "সাউন্ড কমাও", "volume komao", "awaz komao",
        "वॉल्यूम कम करो", "आवाज कम करो", "आवाज़ कम करो", "साउंड कम करो", "volume kam karo", "awaz kam karo",
      )
    ) {
      return JunoIntent.VolumeDown
    }

    if (matchesAny(lc, "mute", "volume mute", "মিউট", "মিউট করো", "म्यूट", "म्यूट करो")) {
      return JunoIntent.VolumeMute
    }

    // 4. Playback Controls
    if (matchesAny(
        lc,
        "pause", "pause music", "pause song", "stop music", "stop song",
        "গান থামাও", "মিউজিক থামাও", "থামাও", "পজ", "পজ করো", "gan thamao",
        "गाना रोको", "म्यूजिक रोको", "रोको", "पॉज", "gana roko",
      )
    ) {
      return JunoIntent.Pause
    }

    if (matchesAny(
        lc,
        "resume", "resume music", "continue music", "unpause",
        "আবার চালাও", "গান আবার চালাও", "फिर से चलाओ",
      )
    ) {
      return JunoIntent.Resume
    }

    if (matchesAny(
        lc,
        "next", "next song", "next track", "skip", "skip song",
        "পরের গান", "নেক্সট", "নেক্সট সং", "porer gan",
        "अगला गाना", "नेक्स्ट", "नेक्स्ट सॉन्ग", "agla gana",
      )
    ) {
      return JunoIntent.NextSong
    }

    if (matchesAny(
        lc,
        "previous", "previous song", "previous track", "prev", "back song",
        "আগের গান", "পিছনের গান", "ager gan",
        "पिछला गाना", "प्रीवियस", "pichla gana",
      )
    ) {
      return JunoIntent.PreviousSong
    }

    // 5. Generic Play Offline / Play Music
    if (matchesAny(
        lc,
        "play my offline songs", "play offline songs", "play offline music", "play offline", "my offline songs",
        "অফলাইন গান চালাও", "অফলাইনের গান চালাও", "আমার অফলাইন গান চালাও", "অফলাইন গান",
        "ऑफलाइन गाने चलाओ", "ऑफलाइन गाना चलाओ", "मेरे ऑफलाइन गाने चलाओ",
      )
    ) {
      return JunoIntent.PlayOfflineMusic
    }

    if (matchesAny(
        lc,
        "play music", "play song", "play songs", "play some music", "start music", "play my music",
        "গান চালাও", "মিউজিক চালাও", "গান বাজাও", "gan chalao",
        "गाना चलाओ", "गाना बजाओ", "म्यूजिक चलाओ", "गानें चलाओ", "gana chalao", "gana bajao",
      )
    ) {
      return JunoIntent.PlayMusic
    }

    // 6. Search / Play specific artist or song query ("Play Enrique Iglesias", "<query> গান চালাও", "Search ...")
    extractPlayOrSearchQuery(originalCmd)?.let { (isSearchOnly, query) ->
      if (query.isNotBlank()) {
        return if (isSearchOnly) JunoIntent.SearchMusic(query) else JunoIntent.PlaySearch(query)
      }
    }

    return JunoIntent.Unknown(originalCmd)
  }

  private fun extractPlayOrSearchQuery(cmd: String): Pair<Boolean, String>? {
    val trimmed = cmd.trim()
    val lower = trimmed.lowercase()

    // English prefixes
    for (p in listOf("play song ", "play track ", "play music ", "play ")) {
      if (lower.startsWith(p)) {
        val q = trimmed.substring(p.length).trim()
        if (q.isNotEmpty()) return false to q
      }
    }
    for (p in listOf("search for ", "search ", "find song ", "find ")) {
      if (lower.startsWith(p)) {
        val q = trimmed.substring(p.length).trim()
        if (q.isNotEmpty()) return true to q
      }
    }

    // Bengali / Hindi suffixes & prefixes
    val bnHiPlaySuffixes = listOf(
      "গান চালাও", "গান বাজাও", "মিউজিক চালাও", "গান", "gan chalao",
      "गाना चलाओ", "गाना बजाओ", "सॉन्ग चलाओ", "गाना", "gana chalao", "gana bajao",
    )
    for (s in bnHiPlaySuffixes) {
      if (lower.endsWith(s) && lower.length > s.length + 1) {
        val q = trimmed.substring(0, trimmed.length - s.length).trim()
        if (q.isNotEmpty()) return false to q
      }
    }
    val bnHiSearchPrefixes = listOf("খোঁজো ", "খুঁজে দাও ", "সার্চ ", "खोजो ", "सर्च ", "ढूंढो ")
    for (p in bnHiSearchPrefixes) {
      if (lower.startsWith(p)) {
        val q = trimmed.substring(p.length).trim()
        if (q.isNotEmpty()) return true to q
      }
    }
    val bnHiSearchSuffixes = listOf("খোঁজো", "সার্চ করো", "खोजो", "सर्च करो")
    for (s in bnHiSearchSuffixes) {
      if (lower.endsWith(s) && lower.length > s.length + 1) {
        val q = trimmed.substring(0, trimmed.length - s.length).trim()
        if (q.isNotEmpty()) return true to q
      }
    }

    return null
  }

  private fun matchesAny(lc: String, vararg phrases: String): Boolean {
    return phrases.any { p -> lc == p || lc.contains(p) }
  }

  private fun normalize(text: String): String {
    return text.trim().lowercase().replace(Regex("[,.:!?।]+$"), "").replace(Regex("\\s+"), " ")
  }
}
