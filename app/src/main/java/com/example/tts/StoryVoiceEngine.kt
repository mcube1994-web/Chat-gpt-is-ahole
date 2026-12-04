package com.example.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

data class VoiceOption(
  val name: String,
  val localeTag: String,
  val languageLabel: String,
  val qualityLabel: String,
  val isNetwork: Boolean,
)

data class StoryVoiceState(
  val isReady: Boolean = false,
  val isSpeaking: Boolean = false,
  val isPaused: Boolean = false,
  val bookId: String = "",
  val bookTitle: String = "",
  val chapterTitle: String = "",
  val chapterIndex: Int = 0,
  val paragraphs: List<String> = emptyList(),
  val currentParagraphIndex: Int = 0,
  val speechRate: Float = 0.95f,
  val pitch: Float = 1.0f,
  val activeLanguage: String = "bn-IN",
  val selectedVoiceName: String = "",
  val availableVoices: List<VoiceOption> = emptyList(),
  val voiceQualityHint: String = "Initializing Story Voice...",
  val cachedAudioPath: String? = null,
  val isCachingOffline: Boolean = false,
)

/**
 * MMS Story Voice — Natural-cadence narrator supporting Bengali, Hindi, and English.
 * Splits paragraphs by punctuation (।, ., ?, !, ,) and inserts natural breath pauses
 * rather than flat robotic single-block speech.
 */
object StoryVoiceEngine {
  private var tts: TextToSpeech? = null
  private var appContext: Context? = null

  private val _state = MutableStateFlow(StoryVoiceState())
  val state: StateFlow<StoryVoiceState> = _state.asStateFlow()

  private val chunkQueue = mutableListOf<SpeechChunk>()
  private var currentChunkCursor = 0
  private var onStateChangedCallback: (() -> Unit)? = null

  private data class SpeechChunk(
    val paragraphIndex: Int,
    val text: String,
    val pauseAfterMs: Long,
  )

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
                  _state.value = _state.value.copy(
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
                if (!_state.value.isSpeaking || _state.value.isPaused) return
                val next = currentChunkCursor + 1
                if (next < chunkQueue.size) {
                  currentChunkCursor = next
                  speakCurrentChunk()
                } else {
                  _state.value = _state.value.copy(isSpeaking = false, isPaused = false)
                  onStateChangedCallback?.invoke()
                }
              }

              @Deprecated("Deprecated in Java")
              override fun onError(utteranceId: String?) {
                if (utteranceId == "cache_export") {
                  _state.value = _state.value.copy(isCachingOffline = false)
                }
              }
            }
          )
          refreshVoices()
          _state.value = _state.value.copy(isReady = true)
        } else {
          _state.value = _state.value.copy(
            isReady = false,
            voiceQualityHint = "TTS engine unavailable on this device",
          )
        }
      }
  }

  fun refreshVoices() {
    val engine = tts ?: return
    val allVoices = runCatching { engine.voices?.toList().orEmpty() }.getOrDefault(emptyList())
    val targetLangs = setOf("bn", "hi", "en")
    val filtered =
      allVoices
        .filter { v -> v.locale.language in targetLangs }
        .sortedWith(
          compareByDescending<Voice> { it.quality }
            .thenByDescending { !it.isNetworkConnectionRequired }
            .thenBy { it.locale.language }
        )
        .map { v ->
          val langLabel =
            when (v.locale.language) {
              "bn" -> "Bengali (${v.locale.country})"
              "hi" -> "Hindi (${v.locale.country})"
              else -> "English (${v.locale.country})"
            }
          val qLabel =
            when {
              v.quality >= Voice.QUALITY_VERY_HIGH -> "Studio Neural"
              v.quality >= Voice.QUALITY_HIGH -> "Natural High"
              v.quality >= Voice.QUALITY_NORMAL -> "Standard"
              else -> "Compact"
            }
          VoiceOption(
            name = v.name,
            localeTag = v.locale.toLanguageTag(),
            languageLabel = langLabel,
            qualityLabel = qLabel,
            isNetwork = v.isNetworkConnectionRequired,
          )
        }

    val bestDefault =
      filtered.firstOrNull { it.localeTag.startsWith("bn") }
        ?: filtered.firstOrNull { it.localeTag.startsWith("en") }
        ?: filtered.firstOrNull()

    val hint =
      when {
        filtered.any { it.localeTag.startsWith("bn") } ->
          "Bengali, Hindi & English natural voices ready (${filtered.size} voices)"
        filtered.isNotEmpty() ->
          "English/Hindi voices ready • Install Bengali voice data in Android TTS settings for Bangla"
        else -> "Using system default voice"
      }

    _state.value =
      _state.value.copy(
        availableVoices = filtered,
        selectedVoiceName = _state.value.selectedVoiceName.ifEmpty { bestDefault?.name ?: "" },
        voiceQualityHint = hint,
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
  ) {
    val ctx = appContext ?: return
    init(ctx)
    autoPickLanguageForText(paragraphs.take(3).joinToString(" "), languageHint)

    _state.value =
      _state.value.copy(
        bookId = bookId,
        bookTitle = bookTitle,
        chapterTitle = chapterTitle,
        chapterIndex = chapterIndex,
        paragraphs = paragraphs,
        currentParagraphIndex = startParagraph.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0)),
      )

    buildNaturalSpeechQueue(paragraphs, startParagraph)
    if (chunkQueue.isNotEmpty()) {
      currentChunkCursor = 0
      _state.value = _state.value.copy(isSpeaking = true, isPaused = false)
      StoryVoiceService.startOrUpdate(ctx)
      speakCurrentChunk()
    }
  }

  private fun autoPickLanguageForText(sample: String, hint: String) {
    val hasBengali = sample.any { it in '\u0980'..'\u09FF' } || hint.contains("ben", true) || hint.equals("bn", true)
    val hasHindi = sample.any { it in '\u0900'..'\u097F' } || hint.contains("hin", true) || hint.equals("hi", true)
    val targetPrefix =
      when {
        hasBengali -> "bn"
        hasHindi -> "hi"
        else -> "en"
      }
    val bestVoice =
      _state.value.availableVoices.firstOrNull { it.localeTag.startsWith(targetPrefix) }
    if (bestVoice != null) {
      selectVoice(bestVoice.name)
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

  fun selectVoice(voiceName: String) {
    val engine = tts ?: return
    val voice = runCatching { engine.voices?.firstOrNull { it.name == voiceName } }.getOrNull()
    if (voice != null) {
      engine.voice = voice
      _state.value =
        _state.value.copy(
          selectedVoiceName = voice.name,
          activeLanguage = voice.locale.toLanguageTag(),
        )
    }
  }

  fun setSpeechRate(rate: Float) {
    val clamped = rate.coerceIn(0.6f, 1.8f)
    _state.value = _state.value.copy(speechRate = clamped)
    tts?.setSpeechRate(clamped)
  }

  fun setPitch(pitch: Float) {
    val clamped = pitch.coerceIn(0.75f, 1.35f)
    _state.value = _state.value.copy(pitch = clamped)
    tts?.setPitch(clamped)
  }

  fun pause() {
    tts?.stop()
    _state.value = _state.value.copy(isSpeaking = false, isPaused = true)
    onStateChangedCallback?.invoke()
  }

  fun resume() {
    val ctx = appContext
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
    tts?.stop()
    chunkQueue.clear()
    currentChunkCursor = 0
    _state.value = _state.value.copy(isSpeaking = false, isPaused = false)
    appContext?.let { StoryVoiceService.stopService(it) }
  }

  fun cacheCurrentChapterToAudioFile() {
    val ctx = appContext ?: return
    val engine = tts ?: return
    val st = _state.value
    if (st.paragraphs.isEmpty()) return
    val dir = File(ctx.filesDir, "tts_cache").apply { mkdirs() }
    val outFile = File(dir, "${st.bookId}_ch${st.chapterIndex}.wav")
    val combined = st.paragraphs.joinToString("\n\n").take(3800)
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

  private fun buildNaturalSpeechQueue(paragraphs: List<String>, startParagraph: Int) {
    chunkQueue.clear()
    for (pIdx in startParagraph until paragraphs.size) {
      val para = paragraphs[pIdx].trim()
      if (para.isEmpty()) continue
      // Split naturally on sentence terminators (English + Bengali Dari '।')
      val sentences =
        para.split(Regex("(?<=[।.!?])\\s+"))
          .map { it.trim() }
          .filter { it.isNotEmpty() }

      sentences.forEachIndexed { sIdx, sentence ->
        val isLastInPara = sIdx == sentences.lastIndex
        // Slight breath pause between sentences, longer pause at end of paragraph
        val pause = if (isLastInPara) 420L else 180L
        chunkQueue.add(SpeechChunk(paragraphIndex = pIdx, text = sentence, pauseAfterMs = pause))
      }
    }
  }

  private fun speakCurrentChunk() {
    val engine = tts ?: return
    val chunk = chunkQueue.getOrNull(currentChunkCursor) ?: return
    val st = _state.value
    engine.setSpeechRate(st.speechRate)
    engine.setPitch(st.pitch)
    val utteranceId = "p_${chunk.paragraphIndex}_$currentChunkCursor"
    engine.speak(chunk.text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    if (chunk.pauseAfterMs > 0L) {
      engine.playSilentUtterance(chunk.pauseAfterMs, TextToSpeech.QUEUE_ADD, "pause_$currentChunkCursor")
    }
  }
}
