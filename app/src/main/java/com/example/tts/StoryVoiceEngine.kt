package com.example.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.reader.BookChapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class VoiceOption(
  val name: String,
  val localeTag: String,
  val languageLabel: String,
  val qualityLabel: String,
  val isNetwork: Boolean,
  val naturalnessScore: Int = 0,
  val isNeural: Boolean = false,
)

data class StoryVoiceState(
  val isReady: Boolean = false,
  val isSpeaking: Boolean = false,
  val isPaused: Boolean = false,
  val bookId: String = "",
  val bookTitle: String = "",
  val chapterTitle: String = "",
  val chapterIndex: Int = 0,
  val totalChapters: Int = 1,
  val paragraphs: List<String> = emptyList(),
  val currentParagraphIndex: Int = 0,
  val speechRate: Float = 0.96f,
  val pitch: Float = 1.0f,
  val activeLanguage: String = "en-US",
  val selectedVoiceName: String = "",
  val selectedVoiceQualityLabel: String = "Neural Human Voice",
  val availableVoices: List<VoiceOption> = emptyList(),
  val voiceQualityHint: String = "Initializing Neural Story Voice...",
  val continuousReadEnabled: Boolean = true,
  val sleepTimerMinutes: Int? = null,
  val sleepTimerRemainingMs: Long = 0L,
  val cachedAudioPath: String? = null,
  val isCachingOffline: Boolean = false,
)

/**
 * MMS Story Voice — Natural-cadence human neural narrator for eBooks & Audiobooks.
 * - Prioritizes Neural / Wavenet / Studio human voices over mechanical compact voices.
 * - Cleans markup/citations & splits clauses smoothly for continuous multi-chapter reading.
 * - Supports optional user-set sleep timer strictly bounded to 15 min .. 2 hr (15..120 min),
 *   and reads continuously without interrupting unless paused, finished, or user timer expires.
 */
object StoryVoiceEngine {
  const val MIN_SLEEP_TIMER_MINUTES = 15
  const val MAX_SLEEP_TIMER_MINUTES = 120
  val SLEEP_TIMER_PRESETS_MINUTES = listOf(15, 30, 45, 60, 90, 120)

  private var tts: TextToSpeech? = null
  private var appContext: Context? = null

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var sleepTimerJob: Job? = null

  private val _state = MutableStateFlow(StoryVoiceState())
  val state: StateFlow<StoryVoiceState> = _state.asStateFlow()

  private val chunkQueue = mutableListOf<SpeechChunk>()
  private var currentChunkCursor = 0
  private var registeredBookId: String = ""
  private var registeredBookTitle: String = ""
  private var registeredLanguageHint: String = ""
  private var registeredChapters: List<BookChapter> = emptyList()
  private var pendingPreferredVoiceName: String = ""
  private var onStateChangedCallback: (() -> Unit)? = null
  private var onChapterAdvancedCallback: ((bookId: String, chapterIndex: Int, totalChapters: Int) -> Unit)? = null
  private var onPlaybackStartedCallback: (() -> Unit)? = null

  internal data class SpeechChunk(
    val paragraphIndex: Int,
    val text: String,
    val pauseAfterMs: Long,
  )

  fun setOnChapterAdvancedListener(listener: ((bookId: String, chapterIndex: Int, totalChapters: Int) -> Unit)?) {
    onChapterAdvancedCallback = listener
  }

  fun setOnPlaybackStartedListener(listener: (() -> Unit)?) {
    onPlaybackStartedCallback = listener
  }

  fun clampSleepTimerMinutes(minutes: Int): Int =
    minutes.coerceIn(MIN_SLEEP_TIMER_MINUTES, MAX_SLEEP_TIMER_MINUTES)

  /**
   * Sets a user-defined reading/listening timer strictly between 15 and 120 minutes (2 hr),
   * or clears the timer when null/<=0 so human narration continues uninterrupted.
   */
  fun setSleepTimerMinutes(minutes: Int?): Int? {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    if (minutes == null || minutes <= 0) {
      _state.value =
        _state.value.copy(
          sleepTimerMinutes = null,
          sleepTimerRemainingMs = 0L,
        )
      onStateChangedCallback?.invoke()
      return null
    }
    val bounded = clampSleepTimerMinutes(minutes)
    val totalMs = bounded * 60_000L
    _state.value =
      _state.value.copy(
        sleepTimerMinutes = bounded,
        sleepTimerRemainingMs = totalMs,
      )
    onStateChangedCallback?.invoke()

    sleepTimerJob =
      scope.launch {
        while (isActive) {
          delay(1_000L)
          val cur = _state.value
          if (cur.sleepTimerMinutes == null) break
          if (!cur.isSpeaking) continue
          val nextRemaining = (cur.sleepTimerRemainingMs - 1_000L).coerceAtLeast(0L)
          if (nextRemaining <= 0L) {
            _state.value =
              cur.copy(
                sleepTimerMinutes = null,
                sleepTimerRemainingMs = 0L,
              )
            pause()
            break
          } else {
            _state.value = cur.copy(sleepTimerRemainingMs = nextRemaining)
            if (nextRemaining % 15_000L == 0L) {
              onStateChangedCallback?.invoke()
            }
          }
        }
      }
    return bounded
  }

  fun formatRemainingTimer(remainingMs: Long): String {
    if (remainingMs <= 0L) return "Off"
    val totalSec = (remainingMs / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
      String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
      String.format(Locale.US, "%02d:%02d", mins, secs)
    }
  }

  fun init(context: Context, onUpdate: (() -> Unit)? = null) {
    appContext = context.applicationContext
    if (onUpdate != null) onStateChangedCallback = onUpdate
    if (tts != null) return

    tts =
      TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
          val engine = tts ?: return@TextToSpeech
          engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
              override fun onStart(utteranceId: String?) {
                val paraIdx = utteranceId?.substringAfter("p_")?.substringBefore("_")?.toIntOrNull()
                if (paraIdx != null) {
                  _state.value =
                    _state.value.copy(
                      currentParagraphIndex = paraIdx,
                      isSpeaking = true,
                      isPaused = false,
                    )
                  onStateChangedCallback?.invoke()
                }
              }

              override fun onDone(utteranceId: String?) {
                if (utteranceId == "cache_export") {
                  _state.value = _state.value.copy(isCachingOffline = false)
                  return
                }
                if (utteranceId?.startsWith("pause_") == true) {
                  return
                }
                if (!_state.value.isSpeaking || _state.value.isPaused) return
                val next = currentChunkCursor + 1
                if (next < chunkQueue.size) {
                  currentChunkCursor = next
                  speakCurrentChunk()
                } else {
                  handleEndOfCurrentChapter()
                }
              }

              @Deprecated("Deprecated in Java")
              override fun onError(utteranceId: String?) {
                handleUtteranceError(utteranceId)
              }

              override fun onError(utteranceId: String?, errorCode: Int) {
                handleUtteranceError(utteranceId)
              }
            }
          )
          refreshVoices()
          val st = _state.value
          engine.setSpeechRate(st.speechRate)
          engine.setPitch(st.pitch)
          val preferred = pendingPreferredVoiceName.ifBlank { st.selectedVoiceName }
          if (preferred.isNotBlank()) {
            selectVoice(preferred)
          }
          _state.value = _state.value.copy(isReady = true)
          if (_state.value.isSpeaking && chunkQueue.isNotEmpty()) {
            speakCurrentChunk()
          }
        } else {
          _state.value =
            _state.value.copy(
              isReady = false,
              voiceQualityHint = "TTS engine unavailable on this device",
            )
        }
      }
  }

  private fun handleUtteranceError(utteranceId: String?) {
    if (utteranceId == "cache_export") {
      _state.value = _state.value.copy(isCachingOffline = false)
      return
    }
    if (!_state.value.isSpeaking || _state.value.isPaused) return
    // If a cloud/network neural voice failed while offline, step cleanly to best installed local neural voice
    val currentVoice = _state.value.availableVoices.firstOrNull { it.name == _state.value.selectedVoiceName }
    if (currentVoice?.isNetwork == true) {
      val langPrefix = currentVoice.localeTag.substringBefore("-").lowercase()
      val localFallback =
        _state.value.availableVoices
          .filter { !it.isNetwork && it.localeTag.lowercase().startsWith(langPrefix) }
          .maxByOrNull { it.naturalnessScore }
          ?: _state.value.availableVoices.firstOrNull { !it.isNetwork }
      if (localFallback != null && localFallback.name != currentVoice.name) {
        selectVoice(localFallback.name)
        speakCurrentChunk()
        return
      }
    }
    val next = currentChunkCursor + 1
    if (next < chunkQueue.size) {
      currentChunkCursor = next
      speakCurrentChunk()
    } else {
      handleEndOfCurrentChapter()
    }
  }

  private fun handleEndOfCurrentChapter() {
    val cur = _state.value
    val hasMoreChapters =
      cur.continuousReadEnabled &&
        registeredBookId == cur.bookId &&
        cur.chapterIndex + 1 < registeredChapters.size

    if (hasMoreChapters) {
      val nextIdx = cur.chapterIndex + 1
      val nextChapter = registeredChapters[nextIdx]
      val nextParas = nextChapter.paragraphs.ifEmpty { listOf(nextChapter.title) }
      _state.value =
        cur.copy(
          chapterTitle = nextChapter.title,
          chapterIndex = nextIdx,
          totalChapters = registeredChapters.size,
          paragraphs = nextParas,
          currentParagraphIndex = 0,
          isSpeaking = true,
          isPaused = false,
        )
      buildNaturalSpeechQueue(nextParas, startParagraph = 0, chapterIntro = nextChapter.title)
      currentChunkCursor = 0
      onChapterAdvancedCallback?.invoke(cur.bookId, nextIdx, registeredChapters.size)
      onStateChangedCallback?.invoke()
      if (chunkQueue.isNotEmpty()) {
        speakCurrentChunk()
        return
      }
    }

    _state.value = cur.copy(isSpeaking = false, isPaused = false)
    onStateChangedCallback?.invoke()
  }

  /**
   * Computes a human-naturalness ranking score so Android's Neural / Wavenet / Studio human
   * voices beat robotic compact / eSpeak / pico engines cleanly.
   */
  fun scoreVoiceNaturalness(
    name: String,
    quality: Int,
    isNetworkRequired: Boolean,
    features: Set<String> = emptySet(),
  ): Int {
    val lower = name.lowercase()
    var score = 0
    score +=
      when {
        quality >= Voice.QUALITY_VERY_HIGH -> 350
        quality >= Voice.QUALITY_HIGH -> 220
        quality >= Voice.QUALITY_NORMAL -> 100
        else -> 20
      }
    if (
      lower.contains("neural") ||
        lower.contains("wavenet") ||
        lower.contains("studio") ||
        lower.contains("natural") ||
        lower.contains("journey") ||
        lower.contains("chirp")
    ) {
      score += 360
    }
    // Modern Google Speech Services multi-speaker neural packs (-sfg / -x- / -network / v3)
    if (lower.contains("-x-") || lower.contains("v3") || lower.contains("sfg")) {
      score += 240
    }
    if (isNetworkRequired || lower.contains("network")) {
      score += 140
    }
    if (
      lower.contains("espeak") ||
        lower.contains("pico") ||
        lower.contains("compact") ||
        lower.contains("robot") ||
        lower.contains("-low")
    ) {
      score -= 300
    }
    if (features.any { it.contains("notInstalled", ignoreCase = true) }) {
      score -= 500
    }
    return score
  }

  fun isHumanNeuralVoiceName(name: String, quality: Int, isNetworkRequired: Boolean): Boolean {
    val lower = name.lowercase()
    return quality >= Voice.QUALITY_HIGH ||
      isNetworkRequired ||
      lower.contains("neural") ||
      lower.contains("wavenet") ||
      lower.contains("studio") ||
      lower.contains("natural") ||
      lower.contains("-x-") ||
      lower.contains("network")
  }

  fun rankVoiceOptions(candidates: List<VoiceOption>): List<VoiceOption> =
    candidates.sortedWith(
      compareByDescending<VoiceOption> { it.naturalnessScore }
        .thenByDescending { it.isNeural }
        .thenBy { it.languageLabel }
    )

  fun refreshVoices() {
    val engine = tts ?: return
    val allVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
    val defaultLang = Locale.getDefault().language.lowercase()
    val targetLangs = setOf("en", "bn", "hi", defaultLang)
    val rawOptions =
      allVoices
        .filter { v -> v.locale.language.lowercase() in targetLangs }
        .map { v ->
          val features = runCatching { v.features.orEmpty() }.getOrDefault(emptySet())
          val natScore = scoreVoiceNaturalness(v.name, v.quality, v.isNetworkConnectionRequired, features)
          val neural = isHumanNeuralVoiceName(v.name, v.quality, v.isNetworkConnectionRequired)
          val langLabel =
            when (v.locale.language.lowercase()) {
              "bn" -> "Bengali (${v.locale.country.ifBlank { "IN" }})"
              "hi" -> "Hindi (${v.locale.country.ifBlank { "IN" }})"
              "en" -> "English (${v.locale.country.ifBlank { "US" }})"
              else -> "${v.locale.displayLanguage} (${v.locale.country})"
            }
          val qLabel =
            when {
              v.name.lowercase().contains("studio") -> "Studio Neural Human"
              v.quality >= Voice.QUALITY_VERY_HIGH && v.isNetworkConnectionRequired -> "HD Neural Cloud Voice"
              v.quality >= Voice.QUALITY_VERY_HIGH -> "HD Neural Voice"
              v.quality >= Voice.QUALITY_HIGH -> "Natural Human Voice"
              v.quality >= Voice.QUALITY_NORMAL -> "Standard Voice"
              else -> "Compact"
            }
          VoiceOption(
            name = v.name,
            localeTag = v.locale.toLanguageTag(),
            languageLabel = langLabel,
            qualityLabel = qLabel,
            isNetwork = v.isNetworkConnectionRequired,
            naturalnessScore = natScore,
            isNeural = neural,
          )
        }

    val ranked = rankVoiceOptions(rawOptions)
    val bestDefault =
      ranked.firstOrNull { it.localeTag.lowercase().startsWith("en") && it.isNeural }
        ?: ranked.firstOrNull { it.isNeural }
        ?: ranked.firstOrNull()

    val neuralCount = ranked.count { it.isNeural }
    val hint =
      when {
        neuralCount > 0 ->
          "Human Neural Voice ready ($neuralCount natural voices across English, Hindi & Bengali)"
        ranked.isNotEmpty() ->
          "Natural voices ready (${ranked.size}) • Download Google HD Speech voices in Android Settings for extra realism"
        else -> "Using system default narrator voice"
      }

    val chosenName =
      pendingPreferredVoiceName
        .takeIf { pref -> pref.isNotBlank() && ranked.any { it.name == pref } }
        ?: _state.value.selectedVoiceName.takeIf { cur -> cur.isNotBlank() && ranked.any { it.name == cur } }
        ?: bestDefault?.name.orEmpty()
    val chosenOpt = ranked.firstOrNull { it.name == chosenName } ?: bestDefault

    _state.value =
      _state.value.copy(
        availableVoices = ranked,
        selectedVoiceName = chosenName,
        selectedVoiceQualityLabel = chosenOpt?.qualityLabel ?: "Human Voice",
        voiceQualityHint = hint,
      )
  }

  /**
   * Registers full book chapters so narration advances automatically across chapters
   * and reads continuously without stopping at chapter boundaries.
   */
  fun registerBookChapters(
    bookId: String,
    bookTitle: String,
    chapters: List<BookChapter>,
    languageHint: String = "",
  ) {
    registeredBookId = bookId
    registeredBookTitle = bookTitle
    registeredLanguageHint = languageHint
    registeredChapters = chapters
    if (_state.value.bookId == bookId) {
      _state.value = _state.value.copy(totalChapters = chapters.size.coerceAtLeast(1))
    }
  }

  fun loadBookAndSpeak(
    bookId: String,
    bookTitle: String,
    chapters: List<BookChapter>,
    startChapterIndex: Int = 0,
    startParagraph: Int = 0,
    languageHint: String = "",
  ) {
    registerBookChapters(bookId, bookTitle, chapters, languageHint)
    if (chapters.isEmpty()) return
    val safeCh = startChapterIndex.coerceIn(0, chapters.lastIndex)
    val chapter = chapters[safeCh]
    loadChapterAndSpeak(
      bookId = bookId,
      bookTitle = bookTitle,
      chapterTitle = chapter.title,
      chapterIndex = safeCh,
      paragraphs = chapter.paragraphs,
      startParagraph = startParagraph,
      languageHint = languageHint,
      totalChapters = chapters.size,
    )
  }

  fun loadChapterAndSpeak(
    bookId: String,
    bookTitle: String,
    chapterTitle: String,
    chapterIndex: Int,
    paragraphs: List<String>,
    startParagraph: Int = 0,
    languageHint: String = "",
    totalChapters: Int = registeredChapters.size.takeIf { registeredBookId == bookId && it > 0 } ?: 1,
  ) {
    val ctx = appContext ?: return
    init(ctx)
    onPlaybackStartedCallback?.invoke()

    val preferredStillValid =
      pendingPreferredVoiceName.takeIf { pref ->
        pref.isNotBlank() && _state.value.availableVoices.any { it.name == pref }
      }
    val sampleText = paragraphs.take(4).joinToString(" ")
    if (preferredStillValid != null && matchesLanguageHint(preferredStillValid, sampleText, languageHint)) {
      selectVoice(preferredStillValid)
    } else {
      autoPickLanguageForText(sampleText, languageHint)
    }

    val safeStart = startParagraph.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0))
    _state.value =
      _state.value.copy(
        bookId = bookId,
        bookTitle = bookTitle,
        chapterTitle = chapterTitle,
        chapterIndex = chapterIndex,
        totalChapters = totalChapters.coerceAtLeast(1),
        paragraphs = paragraphs,
        currentParagraphIndex = safeStart,
        continuousReadEnabled = true,
      )

    val intro = if (safeStart == 0 && chapterTitle.isNotBlank()) chapterTitle else null
    buildNaturalSpeechQueue(paragraphs, safeStart, chapterIntro = intro)
    if (chunkQueue.isNotEmpty()) {
      currentChunkCursor = 0
      _state.value = _state.value.copy(isSpeaking = true, isPaused = false)
      StoryVoiceService.startOrUpdate(ctx)
      speakCurrentChunk()
    }
  }

  private fun matchesLanguageHint(voiceName: String, sample: String, hint: String): Boolean {
    val opt = _state.value.availableVoices.firstOrNull { it.name == voiceName } ?: return false
    val lang = detectTargetLanguagePrefix(sample, hint)
    return opt.localeTag.lowercase().startsWith(lang)
  }

  private fun detectTargetLanguagePrefix(sample: String, hint: String): String {
    val hasBengali = sample.any { it in '\u0980'..'\u09FF' } || hint.contains("ben", true) || hint.equals("bn", true)
    val hasHindi = sample.any { it in '\u0900'..'\u097F' } || hint.contains("hin", true) || hint.equals("hi", true)
    return when {
      hasBengali -> "bn"
      hasHindi -> "hi"
      else -> "en"
    }
  }

  private fun autoPickLanguageForText(sample: String, hint: String) {
    val targetPrefix = detectTargetLanguagePrefix(sample, hint)
    val bestVoice =
      _state.value.availableVoices
        .filter { it.localeTag.lowercase().startsWith(targetPrefix) }
        .maxByOrNull { it.naturalnessScore }
    if (bestVoice != null) {
      selectVoice(bestVoice.name, userChosen = false)
    } else {
      val locale =
        when (targetPrefix) {
          "bn" -> Locale("bn", "IN")
          "hi" -> Locale("hi", "IN")
          else -> Locale.US
        }
      tts?.language = locale
      _state.value = _state.value.copy(activeLanguage = locale.toLanguageTag())
    }
  }

  fun selectVoice(voiceName: String, userChosen: Boolean = true) {
    if (userChosen) {
      pendingPreferredVoiceName = voiceName
    }
    val engine = tts
    val voice = runCatching { engine?.voices?.firstOrNull { it.name == voiceName } }.getOrNull()
    val opt = _state.value.availableVoices.firstOrNull { it.name == voiceName }
    if (voice != null && engine != null) {
      engine.voice = voice
      _state.value =
        _state.value.copy(
          selectedVoiceName = voice.name,
          activeLanguage = voice.locale.toLanguageTag(),
          selectedVoiceQualityLabel = opt?.qualityLabel ?: "Human Neural Voice",
        )
      if (_state.value.isSpeaking && !_state.value.isPaused) {
        speakCurrentChunk()
      }
    } else if (opt != null) {
      _state.value =
        _state.value.copy(
          selectedVoiceName = opt.name,
          activeLanguage = opt.localeTag,
          selectedVoiceQualityLabel = opt.qualityLabel,
        )
    }
  }

  fun setSpeechRate(rate: Float) {
    val clamped = rate.coerceIn(0.65f, 1.65f)
    _state.value = _state.value.copy(speechRate = clamped)
    tts?.setSpeechRate(clamped)
  }

  fun setPitch(pitch: Float) {
    val clamped = pitch.coerceIn(0.75f, 1.35f)
    _state.value = _state.value.copy(pitch = clamped)
    tts?.setPitch(clamped)
  }

  fun setContinuousReadEnabled(enabled: Boolean) {
    _state.value = _state.value.copy(continuousReadEnabled = enabled)
  }

  fun pause() {
    tts?.stop()
    _state.value = _state.value.copy(isSpeaking = false, isPaused = true)
    onStateChangedCallback?.invoke()
  }

  fun resume() {
    val ctx = appContext
    onPlaybackStartedCallback?.invoke()
    if (chunkQueue.isEmpty() && _state.value.paragraphs.isNotEmpty()) {
      buildNaturalSpeechQueue(_state.value.paragraphs, _state.value.currentParagraphIndex)
      currentChunkCursor = 0
    }
    if (chunkQueue.isNotEmpty()) {
      _state.value = _state.value.copy(isSpeaking = true, isPaused = false)
      ctx?.let { StoryVoiceService.startOrUpdate(it) }
      speakCurrentChunk()
    }
  }

  fun togglePlayPause() {
    if (_state.value.isSpeaking) pause() else resume()
  }

  fun nextParagraph() {
    val paras = _state.value.paragraphs
    if (paras.isEmpty()) return
    val target = (_state.value.currentParagraphIndex + 1).coerceAtMost(paras.lastIndex)
    jumpToParagraph(target)
  }

  fun previousParagraph() {
    val paras = _state.value.paragraphs
    if (paras.isEmpty()) return
    val target = (_state.value.currentParagraphIndex - 1).coerceAtLeast(0)
    jumpToParagraph(target)
  }

  fun jumpToParagraph(paragraphIndex: Int) {
    val paras = _state.value.paragraphs
    if (paras.isEmpty()) return
    val safe = paragraphIndex.coerceIn(0, paras.lastIndex)
    onPlaybackStartedCallback?.invoke()
    tts?.stop()
    _state.value = _state.value.copy(currentParagraphIndex = safe)
    buildNaturalSpeechQueue(paras, safe)
    currentChunkCursor = 0
    if (chunkQueue.isNotEmpty()) {
      _state.value = _state.value.copy(isSpeaking = true, isPaused = false)
      appContext?.let { StoryVoiceService.startOrUpdate(it) }
      speakCurrentChunk()
    }
  }

  fun stop() {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    tts?.stop()
    chunkQueue.clear()
    currentChunkCursor = 0
    _state.value =
      _state.value.copy(
        isSpeaking = false,
        isPaused = false,
        sleepTimerMinutes = null,
        sleepTimerRemainingMs = 0L,
      )
    appContext?.let { StoryVoiceService.stopService(it) }
  }

  fun cacheCurrentChapterToAudioFile() {
    val ctx = appContext ?: return
    val engine = tts ?: return
    val st = _state.value
    if (st.paragraphs.isEmpty()) return
    val dir = File(ctx.filesDir, "tts_cache").apply { mkdirs() }
    val outFile = File(dir, "${st.bookId}_ch${st.chapterIndex}.wav")
    val combined = st.paragraphs.joinToString("\n\n") { sanitizeForNaturalSpeech(it) }.take(3800)
    _state.value = st.copy(isCachingOffline = true)
    engine.setSpeechRate(st.speechRate)
    engine.setPitch(st.pitch)
    val params = Bundle()
    val res = engine.synthesizeToFile(combined, params, outFile, "cache_export")
    if (res == TextToSpeech.SUCCESS) {
      _state.value = _state.value.copy(cachedAudioPath = outFile.absolutePath)
    } else {
      _state.value = _state.value.copy(isCachingOffline = false)
    }
  }

  /**
   * Strips markdown/bracket citations/URLs and normalizes pauses so narration sounds like a human reader
   * rather than reading punctuation or reference tags robotically.
   */
  fun sanitizeForNaturalSpeech(raw: String): String {
    return raw
      .replace(Regex("https?://\\S+"), " ")
      .replace(Regex("\\[\\d+\\]|\\(p\\.\\s*\\d+\\)"), " ")
      .replace(Regex("[*_`~#]{1,3}"), "")
      .replace("—", ", ")
      .replace("--", ", ")
      .replace(";", ", ")
      .replace(Regex("\\s+([,;:.!?])"), "$1")
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  internal fun splitParagraphIntoNaturalPhrases(paragraphIndex: Int, rawParagraph: String): List<SpeechChunk> {
    val clean = sanitizeForNaturalSpeech(rawParagraph)
    if (clean.isBlank()) return emptyList()
    val sentences =
      clean.split(Regex("(?<=[।.!?])\\s+"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val result = mutableListOf<SpeechChunk>()
    sentences.forEachIndexed { sIdx, sentence ->
      val isLastSentenceInPara = sIdx == sentences.lastIndex
      if (sentence.length <= 165) {
        result.add(
          SpeechChunk(
            paragraphIndex = paragraphIndex,
            text = sentence,
            pauseAfterMs = if (isLastSentenceInPara) 420L else 190L,
          )
        )
      } else {
        // Break overly long sentences gently on clause boundaries for natural human breathing
        val clauses =
          sentence.split(Regex("(?<=[,:])\\s+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val grouped = mutableListOf<String>()
        val buf = StringBuilder()
        clauses.forEach { clause ->
          if (buf.isNotEmpty() && buf.length + clause.length > 140) {
            grouped.add(buf.toString().trim())
            buf.clear()
          }
          if (buf.isNotEmpty()) buf.append(' ')
          buf.append(clause)
        }
        if (buf.isNotEmpty()) grouped.add(buf.toString().trim())
        grouped.forEachIndexed { cIdx, piece ->
          val isLastClause = cIdx == grouped.lastIndex
          val pause =
            when {
              isLastClause && isLastSentenceInPara -> 420L
              isLastClause -> 190L
              else -> 95L
            }
          result.add(SpeechChunk(paragraphIndex = paragraphIndex, text = piece, pauseAfterMs = pause))
        }
      }
    }
    return result
  }

  private fun buildNaturalSpeechQueue(
    paragraphs: List<String>,
    startParagraph: Int,
    chapterIntro: String? = null,
  ) {
    chunkQueue.clear()
    val cleanIntro = chapterIntro?.let { sanitizeForNaturalSpeech(it) }.orEmpty()
    val firstPara = paragraphs.getOrNull(startParagraph)?.let { sanitizeForNaturalSpeech(it) }.orEmpty()
    if (cleanIntro.isNotBlank() && !firstPara.startsWith(cleanIntro, ignoreCase = true)) {
      chunkQueue.add(
        SpeechChunk(
          paragraphIndex = startParagraph,
          text = cleanIntro,
          pauseAfterMs = 460L,
        )
      )
    }
    for (pIdx in startParagraph until paragraphs.size) {
      chunkQueue.addAll(splitParagraphIntoNaturalPhrases(pIdx, paragraphs[pIdx]))
    }
  }

  private fun speakCurrentChunk() {
    val engine = tts ?: return
    val chunk = chunkQueue.getOrNull(currentChunkCursor) ?: return
    val st = _state.value
    engine.setSpeechRate(st.speechRate)
    engine.setPitch(st.pitch)
    val utteranceId = "p_${chunk.paragraphIndex}_$currentChunkCursor"
    val params =
      Bundle().apply {
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
      }
    engine.speak(chunk.text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    if (chunk.pauseAfterMs > 0L) {
      engine.playSilentUtterance(chunk.pauseAfterMs, TextToSpeech.QUEUE_ADD, "pause_$currentChunkCursor")
    }
  }
}
